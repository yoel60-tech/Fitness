package com.fitness.core.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ItemLineParserTest {

    @Test
    fun `a quantity and unit after the food are pulled out of the name`() {
        val line = ItemLineParser.parse("אבטיח 50 גרם")

        assertEquals(50.0, line.quantity!!, 1e-9)
        assertEquals("גרם", line.unit)
        assertEquals("אבטיח", line.name)
    }

    @Test
    fun `a quantity and unit before the food work the same`() {
        val line = ItemLineParser.parse("2 כוסות אורז")

        assertEquals(2.0, line.quantity!!, 1e-9)
        // Stored canonical so the matcher agrees with a saved "כוס".
        assertEquals("כוס", line.unit)
        assertEquals("אורז", line.name)
    }

    @Test
    fun `a Hebrew number word counts as a quantity`() {
        val line = ItemLineParser.parse("חצי פיתה")

        assertEquals(0.5, line.quantity!!, 1e-9)
        assertNull(line.unit)
        assertEquals("פיתה", line.name)
    }

    @Test
    fun `a bare food name has no amount at all`() {
        val line = ItemLineParser.parse("אבוקדו")

        assertNull(line.quantity)
        assertNull(line.unit)
        assertEquals("אבוקדו", line.name)
    }

    @Test
    fun `a percentage is part of the name, not a portion`() {
        // Reading the 5 as a quantity would log five tubs of cottage cheese.
        val line = ItemLineParser.parse("קוטג' 5%")

        assertNull(line.quantity)
        assertEquals("קוטג' 5%", line.name)
    }

    @Test
    fun `a number buried in a name is left alone`() {
        // "טונה 160" is a tin size, not two portions of something.
        val line = ItemLineParser.parse("טונה 160")

        assertNull(line.quantity)
        assertEquals("טונה 160", line.name)
    }

    @Test
    fun `a multi-word food keeps all of its words`() {
        val line = ItemLineParser.parse("100 גרם אורז מלא")

        assertEquals(100.0, line.quantity!!, 1e-9)
        assertEquals("גרם", line.unit)
        assertEquals("אורז מלא", line.name)
    }

    @Test
    fun `a unit with no number is still recognised`() {
        val line = ItemLineParser.parse("כוס קפה")

        assertNull(line.quantity)
        assertEquals("כוס", line.unit)
        assertEquals("קפה", line.name)
    }

    @Test
    fun `extra whitespace does not change the reading`() {
        val line = ItemLineParser.parse("   אבטיח    50   גרם  ")

        assertEquals(50.0, line.quantity!!, 1e-9)
        assertEquals("אבטיח", line.name)
    }

    @Test
    fun `a blank line is empty rather than a crash`() {
        val line = ItemLineParser.parse("   ")

        assertNull(line.quantity)
        assertEquals("", line.name)
        assertEquals(true, line.isEmpty)
    }

    @Test
    fun `a decimal written with a comma is read as a decimal`() {
        val line = ItemLineParser.parse("1,5 כוס חלב")

        assertEquals(1.5, line.quantity!!, 1e-9)
        assertEquals("כוס", line.unit)
        assertEquals("חלב", line.name)
    }

    @Test
    fun `tens are numbers too`() {
        // The reported bug: "לחם תכלת חמישים גרם" read as a food called
        // "לחם תכלת חמישים", matched nothing saved, and went to the AI.
        val line = ItemLineParser.parse("לחם תכלת חמישים גרם")

        assertEquals(50.0, line.quantity!!, 1e-9)
        assertEquals("גרם", line.unit)
        assertEquals("לחם תכלת", line.name)
    }

    @Test
    fun `hundreds are numbers too`() {
        val line = ItemLineParser.parse("מאה גרם אורז")

        assertEquals(100.0, line.quantity!!, 1e-9)
        assertEquals("אורז", line.name)
    }

    @Test
    fun `a number joined by and is one number`() {
        val line = ItemLineParser.parse("לחם חמישים וחמש גרם")

        assertEquals(55.0, line.quantity!!, 1e-9)
        assertEquals("גרם", line.unit)
        assertEquals("לחם", line.name)
    }

    @Test
    fun `a word starting with vav that is not a number stays in the name`() {
        // "וניל" must not be read as "and nothing".
        val line = ItemLineParser.parse("2 גביע יוגורט וניל")

        assertEquals(2.0, line.quantity!!, 1e-9)
        assertTrue(line.name.contains("וניל"))
    }

    @Test
    fun `a quarter is a quantity`() {
        val line = ItemLineParser.parse("רבע אבטיח")

        assertEquals(0.25, line.quantity!!, 1e-9)
        assertEquals("אבטיח", line.name)
    }

    // ---- amountFor: the food is already known, so a bare number is safe ----

    @Test
    fun `a bare number after a known name is a quantity, not part of it`() {
        // The reported bug: pick "קוטג' 5%" from the list, type "50" with no
        // unit word, and plain parse() would read the whole line back as one
        // still-unresolved name — exactly the "טונה 160" protection, applied
        // to a food that is not unresolved any more.
        val amount = ItemLineParser.amountFor("קוטג' 5% 50", "קוטג' 5%")

        assertEquals(50.0, amount.quantity!!, 1e-9)
        assertNull(amount.unit)
        assertEquals("", amount.name)
    }

    @Test
    fun `a unit word after a known name still works`() {
        val amount = ItemLineParser.amountFor("קוטג' 5% 50 גרם", "קוטג' 5%")

        assertEquals(50.0, amount.quantity!!, 1e-9)
        assertEquals("גרם", amount.unit)
    }

    @Test
    fun `nothing typed yet after the pick is no amount at all`() {
        val amount = ItemLineParser.amountFor("קוטג' 5% ", "קוטג' 5%")

        assertNull(amount.quantity)
    }

    @Test
    fun `punctuation differences between the box and the name do not matter`() {
        // A curly apostrophe in the box against a straight one in the saved
        // name — HebrewFoodText.normalize is what makes these the same food.
        val amount = ItemLineParser.amountFor("קוטג׳ 5% 200", "קוטג' 5%")

        assertEquals(200.0, amount.quantity!!, 1e-9)
    }

    @Test
    fun `text that no longer opens with the name falls back to a plain parse`() {
        // The name really was edited away — this is the one case where
        // amountFor should behave exactly like parse() on the whole line.
        val amount = ItemLineParser.amountFor("משהו אחר לגמרי", "קוטג' 5%")

        assertEquals(ItemLineParser.parse("משהו אחר לגמרי"), amount)
    }
}

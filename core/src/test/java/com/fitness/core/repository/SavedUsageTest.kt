package com.fitness.core.repository

import com.fitness.core.model.MealItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rule these pin down: a use is counted for what reached the diary, not
 * for what the matcher recognised on the way there.
 */
class SavedUsageTest {

    private fun item(name: String) = MealItem(name = name, quantity = 1.0, unit = "יחידה")

    private fun use(name: String, id: String = name, isMeal: Boolean = false) =
        SavedUse(id = id, isMeal = isMeal, name = name)

    @Test
    fun `a recognised row that reached the diary is counted`() {
        val used = resolveSavedUses(
            items = listOf(item("פיתה"), item("ביצה")),
            candidates = listOf(use("פיתה"), use("ביצה")),
        )

        assertEquals(listOf("פיתה", "ביצה"), used.map { it.name })
    }

    @Test
    fun `a recognised row deleted from the preview is not counted`() {
        // The whole reason counting moved to save time: the preview exists so a
        // wrong match can be removed, and a use recorded before that would rank
        // the home screen around food nobody ate.
        val used = resolveSavedUses(
            items = listOf(item("פיתה")),
            candidates = listOf(use("פיתה"), use("שווארמה")),
        )

        assertEquals(listOf("פיתה"), used.map { it.name })
    }

    @Test
    fun `a row renamed by hand stops counting for the saved food`() {
        // Fails in the safe direction — under-counting delays a band, but
        // counting food that was never eaten corrupts the ordering for good.
        val used = resolveSavedUses(
            items = listOf(item("לחמנייה")),
            candidates = listOf(use("פיתה")),
        )

        assertTrue(used.isEmpty())
    }

    @Test
    fun `niqqud and punctuation do not stop a row counting`() {
        val used = resolveSavedUses(
            items = listOf(item("פִּיתָה!")),
            candidates = listOf(use("פיתה")),
        )

        assertEquals(1, used.size)
    }

    @Test
    fun `the same food logged twice in one meal counts once`() {
        // An occasion, not a portion count: two coffees at breakfast say the
        // same thing about the habit as one does.
        val used = resolveSavedUses(
            items = listOf(item("קפה"), item("קפה")),
            candidates = listOf(use("קפה"), use("קפה")),
        )

        assertEquals(1, used.size)
    }

    @Test
    fun `a meal and an item sharing an id are different documents`() {
        val used = resolveSavedUses(
            items = listOf(item("סלט")),
            candidates = listOf(use("סלט", id = "x", isMeal = true), use("סלט", id = "x", isMeal = false)),
        )

        assertEquals(2, used.size)
        assertEquals(setOf(true, false), used.map { it.isMeal }.toSet())
    }

    @Test
    fun `nothing recognised and nothing logged both mean no writes`() {
        assertTrue(resolveSavedUses(listOf(item("פיתה")), emptyList()).isEmpty())
        assertTrue(resolveSavedUses(emptyList(), listOf(use("פיתה"))).isEmpty())
    }
}

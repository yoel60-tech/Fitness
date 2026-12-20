package com.fitness.core.repository

import com.fitness.core.model.SavedItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The middle band of the home row, and whether it gets a heading.
 *
 * Both were reported as "the frequent meals section does not appear": nothing
 * ever incremented a use count, and even when a band did fill, the screen drew
 * no heading over it.
 */
class SavedListOrderBandTest {

    private val me = "u1"
    private val now = 1_700_000_000_000L
    private val day = 24 * 60 * 60 * 1000L

    private fun entry(
        name: String,
        uses: Int = 0,
        usedDaysAgo: Long? = null,
        pinned: Boolean = false,
        created: Long = now - 30 * day,
    ) = SavedItem(
        id = name,
        ownerId = me,
        name = name,
        useCount = uses,
        lastUsedAtMillis = usedDaysAgo?.let { now - it * day } ?: 0L,
        pinnedBy = if (pinned) listOf(me) else emptyList(),
        createdAtMillis = created,
    )

    private fun home(vararg entries: SavedItem) =
        SavedListOrder.home(entries.toList(), uid = me, nowMillis = now)

    // ---- the cold-start fallback ----

    @Test
    fun `while counts are cold the band shows what was logged lately`() {
        val sections = home(entry("פיתה", uses = 1, usedDaysAgo = 2), entry("אורז"))

        assertEquals(listOf("פיתה"), sections.frequent.map { it.name })
        assertEquals(FrequentBand.RECENT, sections.frequentKind)
    }

    @Test
    fun `something used once long ago does not fill the band`() {
        val sections = home(entry("פיתה", uses = 1, usedDaysAgo = 60), entry("אורז"))

        assertTrue(sections.frequent.isEmpty())
    }

    @Test
    fun `a real habit beats the fallback and takes the band alone`() {
        val sections = home(
            entry("פיתה", uses = 5, usedDaysAgo = 3),
            entry("אורז", uses = 1, usedDaysAgo = 1),
        )

        assertEquals(listOf("פיתה"), sections.frequent.map { it.name })
        assertEquals(FrequentBand.FREQUENT, sections.frequentKind)
        // The once-used one is not promoted alongside it.
        assertTrue(sections.newest.map { it.name }.contains("אורז"))
    }

    @Test
    fun `the fallback does not repeat something already pinned`() {
        val sections = home(entry("פיתה", uses = 1, usedDaysAgo = 1, pinned = true))

        assertEquals(listOf("פיתה"), sections.pinned.map { it.name })
        assertTrue(sections.frequent.isEmpty())
    }

    // ---- headings ----

    @Test
    fun `a frequent band is labelled even when it is the only one`() {
        // The reported symptom: the row rendered as bare chips and the words
        // "הכי שכיחים" never appeared anywhere on screen.
        val sections = home(entry("פיתה", uses = 5, usedDaysAgo = 1))

        assertTrue(sections.frequent.isNotEmpty())
        assertTrue(sections.labelled)
    }

    @Test
    fun `a pinned band alone is labelled`() {
        assertTrue(home(entry("פיתה", pinned = true)).labelled)
    }

    @Test
    fun `a lone newest band stays unlabelled`() {
        // "What you just saved" is the list in save order. A heading over it
        // would name something that is not a fact about the food.
        val sections = home(entry("פיתה"), entry("אורז"))

        assertTrue(sections.pinned.isEmpty())
        assertTrue(sections.frequent.isEmpty())
        assertFalse(sections.labelled)
    }

    @Test
    fun `the plain fallback list is never labelled`() {
        val old = SavedItem(id = "פיתה", ownerId = me, name = "פיתה")

        val sections = SavedListOrder.home(listOf(old), uid = me, nowMillis = now)

        assertTrue(sections.isPlainList)
        assertFalse(sections.labelled)
        assertEquals(listOf("פיתה"), sections.newest.map { it.name })
    }

    @Test
    fun `the fallback band honours the limit`() {
        val many = (1..20).map { entry("פריט $it", uses = 1, usedDaysAgo = 1) }

        val sections = SavedListOrder.home(many, uid = me, limit = 6, nowMillis = now)

        assertEquals(6, sections.frequent.size)
    }
}

package com.fitness.core.repository

import com.fitness.core.model.SavedItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedListOrderTest {

    private val now = 1_000_000_000_000L
    private val day = 24L * 60 * 60 * 1000

    private fun item(name: String, uses: Int = 0, usedDaysAgo: Long? = null) = SavedItem(
        id = name,
        ownerId = "u",
        name = name,
        useCount = uses,
        lastUsedAtMillis = usedDaysAgo?.let { now - it * day } ?: 0L,
    )

    private fun arrange(all: List<SavedItem>, query: String = "") =
        SavedListOrder.arrange(all, query, nowMillis = now)

    private val pita = item("פיתה", uses = 12, usedDaysAgo = 1)
    private val egg = item("ביצה", uses = 5, usedDaysAgo = 2)
    private val rice = item("אורז", uses = 0)
    private val tea = item("תה", uses = 0)
    private val all = listOf(rice, pita, tea, egg)

    // ---- quick add ----

    @Test
    fun `quick add is ordered by how much each is used`() {
        assertEquals(listOf("פיתה", "ביצה"), SavedListOrder.quickAdd(all).map { it.name })
    }

    @Test
    fun `quick add leaves out what has never been used`() {
        val names = SavedListOrder.quickAdd(all).map { it.name }
        assertFalse(names.contains("אורז"))
        assertFalse(names.contains("תה"))
    }

    @Test
    fun `quick add falls back to alphabetical while nothing has been used`() {
        // The day this ships every count is zero — an empty row would read as
        // the feature being broken.
        val fresh = listOf(item("פיתה"), item("אורז"), item("ביצה"))
        assertEquals(listOf("אורז", "ביצה", "פיתה"), SavedListOrder.quickAdd(fresh).map { it.name })
    }

    @Test
    fun `quick add honours its limit`() {
        val many = (1..20).map { item("פריט $it", uses = it) }
        assertEquals(8, SavedListOrder.quickAdd(many).size)
    }

    @Test
    fun `a tie is broken by whichever was used more recently`() {
        val older = item("ישן", uses = 3, usedDaysAgo = 5)
        val newer = item("חדש", uses = 3, usedDaysAgo = 1)
        assertEquals(
            listOf("חדש", "ישן"),
            SavedListOrder.quickAdd(listOf(older, newer)).map { it.name },
        )
    }

    // ---- sections ----

    @Test
    fun `frequent holds what has been used more than once`() {
        assertEquals(listOf("פיתה", "ביצה"), arrange(all).frequent.map { it.name })
    }

    @Test
    fun `something used once lately is recent, not frequent`() {
        // Tried, not yet adopted — but the likeliest thing to be logged next.
        val cereal = item("קורנפלקס", uses = 1, usedDaysAgo = 2)
        val arranged = arrange(all + cereal)
        assertFalse(arranged.frequent.map { it.name }.contains("קורנפלקס"))
        assertEquals(listOf("קורנפלקס"), arranged.recent.map { it.name })
    }

    @Test
    fun `something used once long ago is neither frequent nor recent`() {
        val forgotten = item("שכוח", uses = 1, usedDaysAgo = 60)
        val arranged = arrange(all + forgotten)
        assertTrue(arranged.recent.isEmpty())
        assertTrue(arranged.rest.map { it.name }.contains("שכוח"))
    }

    @Test
    fun `recent is ordered newest first`() {
        val a = item("א", uses = 1, usedDaysAgo = 5)
        val b = item("ב", uses = 1, usedDaysAgo = 1)
        val c = item("ג", uses = 1, usedDaysAgo = 3)
        assertEquals(listOf("ב", "ג", "א"), arrange(listOf(a, b, c)).recent.map { it.name })
    }

    @Test
    fun `an entry never appears in two sections`() {
        val cereal = item("קורנפלקס", uses = 1, usedDaysAgo = 2)
        val arranged = arrange(all + cereal)
        val ids = arranged.frequent.map { it.id } +
            arranged.recent.map { it.id } +
            arranged.rest.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun `every entry appears somewhere`() {
        val cereal = item("קורנפלקס", uses = 1, usedDaysAgo = 2)
        val input = all + cereal
        assertEquals(input.size, arrange(input).all.size)
    }

    @Test
    fun `a frequent entry used lately does not also fill a recent slot`() {
        // פיתה is both most-used and used yesterday; it belongs in one place.
        val arranged = arrange(all)
        assertFalse(arranged.recent.map { it.name }.contains("פיתה"))
    }

    @Test
    fun `the rest is alphabetical, not by usage`() {
        val arranged = arrange(all)
        assertEquals(arranged.rest.map { it.name }.sorted(), arranged.rest.map { it.name })
    }

    @Test
    fun `nothing used yet means one plain alphabetical list`() {
        val fresh = listOf(item("פיתה"), item("אורז"))
        val arranged = arrange(fresh)
        assertTrue(arranged.frequent.isEmpty())
        assertTrue(arranged.recent.isEmpty())
        assertEquals(listOf("אורז", "פיתה"), arranged.rest.map { it.name })
        assertFalse(arranged.isSectioned)
    }

    @Test
    fun `sections honour their limits`() {
        val many = (1..20).map { item("תדיר $it", uses = it + 1, usedDaysAgo = 1) } +
            (1..20).map { item("אחרון $it", uses = 1, usedDaysAgo = 1) }
        val arranged = arrange(many)
        assertEquals(6, arranged.frequent.size)
        assertEquals(6, arranged.recent.size)
    }

    // ---- search ----

    @Test
    fun `a search collapses the sections and ranks matches by usage`() {
        val withRice = all + item("אורז מלא", uses = 9, usedDaysAgo = 3)
        val arranged = arrange(withRice, query = "אורז")
        assertTrue(arranged.frequent.isEmpty())
        assertTrue(arranged.recent.isEmpty())
        assertEquals(listOf("אורז מלא", "אורז"), arranged.rest.map { it.name })
    }

    @Test
    fun `a search matches part of a name`() {
        // Unlike logging a meal, where a fragment must never select a food,
        // a search box is exactly where substring matching belongs.
        assertEquals(listOf("פיתה"), arrange(all, query = "ית").rest.map { it.name })
    }

    @Test
    fun `a search ignores punctuation and case`() {
        assertEquals(listOf("פיתה"), arrange(all, query = "  פִּיתָה!  ").rest.map { it.name })
    }

    @Test
    fun `a search that matches nothing returns nothing`() {
        assertTrue(arrange(all, query = "פיצה").all.isEmpty())
    }
}

class SavedListOrderHomeTest {

    private val ME = "yoel"
    private val OTHER = "riki"


    private val now = 1_000_000_000_000L
    private val day = 24L * 60 * 60 * 1000

    private fun item(
        name: String,
        uses: Int = 0,
        pinnedBy: List<String> = emptyList(),
        createdDaysAgo: Long = 100,
    ) = SavedItem(
        id = name,
        ownerId = "u",
        name = name,
        useCount = uses,
        lastUsedAtMillis = if (uses > 0) now - day else 0L,
        pinnedBy = pinnedBy,
        createdAtMillis = now - createdDaysAgo * day,
    )

    @Test
    fun `pinned comes first however little it is used`() {
        val sections = SavedListOrder.home(uid = ME, all = 
            listOf(item("פיתה", uses = 20), item("תה", uses = 0, pinnedBy = listOf(ME))),
        )
        assertEquals(listOf("תה"), sections.pinned.map { it.name })
        assertEquals(listOf("פיתה"), sections.frequent.map { it.name })
    }

    @Test
    fun `frequent is what has been used more than once`() {
        val sections = SavedListOrder.home(uid = ME, all = 
            listOf(item("פיתה", uses = 9), item("ביצה", uses = 3), item("תה", uses = 1)),
        )
        assertEquals(listOf("פיתה", "ביצה"), sections.frequent.map { it.name })
    }

    @Test
    fun `newest shows something saved today that has never been used`() {
        // Otherwise a thing is invisible on the screen it was saved for until
        // it has been logged twice from somewhere else.
        val sections = SavedListOrder.home(uid = ME, all = 
            listOf(item("פיתה", uses = 9), item("קינואה", uses = 0, createdDaysAgo = 0)),
        )
        assertEquals(listOf("קינואה"), sections.newest.map { it.name })
    }

    @Test
    fun `newest is ordered by when it was saved`() {
        val sections = SavedListOrder.home(uid = ME, all = 
            listOf(
                item("ישן", createdDaysAgo = 10),
                item("חדש", createdDaysAgo = 1),
                item("אמצע", createdDaysAgo = 5),
            ),
        )
        assertEquals(listOf("חדש", "אמצע", "ישן"), sections.newest.map { it.name })
    }

    @Test
    fun `nothing appears in two bands`() {
        val all = listOf(
            item("פיתה", uses = 9, pinnedBy = listOf(ME), createdDaysAgo = 0),
            item("ביצה", uses = 4, createdDaysAgo = 1),
            item("תה", uses = 0, createdDaysAgo = 2),
        )
        val sections = SavedListOrder.home(all, uid = ME)
        val names = sections.pinned.map { it.name } +
            sections.frequent.map { it.name } +
            sections.newest.map { it.name }
        assertEquals(names.size, names.toSet().size)
    }

    @Test
    fun `bands honour the limit`() {
        val many = (1..20).map { item("פריט $it", uses = it + 1, createdDaysAgo = it.toLong()) }
        val sections = SavedListOrder.home(many, uid = ME, limit = 6)
        assertEquals(6, sections.frequent.size)
    }

    @Test
    fun `an empty saved list yields empty bands`() {
        assertTrue(SavedListOrder.home(emptyList<SavedItem>(), uid = ME).isEmpty)
    }
}

class SavedListOrderHomeFallbackTest {

    private val ME = "yoel"

    private fun old(name: String) =
        SavedItem(id = name, ownerId = "u", name = name)

    @Test
    fun `a list saved before counting began still fills the row`() {
        // The regression this exists for: every band's test fails on documents
        // that predate pins, use counts and createdAt, so the quick-add row
        // disappeared entirely from the home screen.
        val sections = SavedListOrder.home(listOf(old("פיתה"), old("אורז"), old("ביצה")), uid = ME)
        assertFalse(sections.isEmpty)
        assertEquals(listOf("אורז", "ביצה", "פיתה"), sections.newest.map { it.name })
    }

    @Test
    fun `the fallback leaves the labelled bands empty so no heading is drawn`() {
        val sections = SavedListOrder.home(listOf(old("פיתה"), old("אורז")), uid = ME)
        assertTrue(sections.pinned.isEmpty())
        assertTrue(sections.frequent.isEmpty())
    }

    @Test
    fun `the fallback yields to real bands as soon as there is one`() {
        val used = SavedItem(id = "u", ownerId = "u", name = "שייק", useCount = 4)
        val sections = SavedListOrder.home(listOf(old("פיתה"), used), uid = ME)
        assertEquals(listOf("שייק"), sections.frequent.map { it.name })
        assertTrue(sections.newest.isEmpty())
    }

    @Test
    fun `an empty saved list stays empty rather than inventing a row`() {
        assertTrue(SavedListOrder.home(emptyList<SavedItem>(), uid = ME).isEmpty)
    }
}


class SavedListOrderPinOwnershipTest {

    private val me = "yoel"
    private val other = "riki"

    private fun item(name: String, pinnedBy: List<String> = emptyList()) =
        SavedItem(id = name, ownerId = "u", name = name, pinnedBy = pinnedBy)

    @Test
    fun `a pin belongs to the person who made it`() {
        val list = listOf(item("קפה", pinnedBy = listOf(other)))
        assertTrue(SavedListOrder.home(list, uid = me).pinned.isEmpty())
        assertEquals(listOf("קפה"), SavedListOrder.home(list, uid = other).pinned.map { it.name })
    }

    @Test
    fun `both can pin the same thing without taking it from each other`() {
        val list = listOf(item("פיתה", pinnedBy = listOf(me, other)))
        assertEquals(1, SavedListOrder.home(list, uid = me).pinned.size)
        assertEquals(1, SavedListOrder.home(list, uid = other).pinned.size)
    }

    @Test
    fun `someone else's pin does not vanish from the shared list`() {
        // It leaves the pinned band, not the app — it is still saved for both.
        val list = listOf(item("קפה", pinnedBy = listOf(other)))
        val mine = SavedListOrder.home(list, uid = me)
        assertEquals(1, mine.pinned.size + mine.frequent.size + mine.newest.size)
    }

    @Test
    fun `a signed-out uid pins nothing`() {
        val list = listOf(item("קפה", pinnedBy = listOf(me)))
        assertTrue(SavedListOrder.home(list, uid = "").pinned.isEmpty())
    }
}

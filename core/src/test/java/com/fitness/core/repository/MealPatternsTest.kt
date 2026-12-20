package com.fitness.core.repository

import com.fitness.core.model.MealEntry
import com.fitness.core.model.MealItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class MealPatternsTest {

    private val zone = ZoneId.of("Asia/Jerusalem")
    private val today = LocalDateTime.of(2026, 9, 4, 12, 0)
    private val now = today.atZone(zone).toInstant().toEpochMilli()

    private fun at(daysAgo: Long, hour: Int, minute: Int = 0, vararg foods: String) = MealEntry(
        id = "$daysAgo-$hour-${foods.joinToString()}",
        eatenAtMillis = today.minusDays(daysAgo)
            .withHour(hour).withMinute(minute)
            .atZone(zone).toInstant().toEpochMilli(),
        items = foods.map { MealItem(name = it, quantity = 1.0, unit = "יחידה", calories = 100) },
    )

    private fun morning(entries: List<MealEntry>, minute: Int = 8 * 60) =
        MealPatterns.atTimeOfDay(entries, minute, nowMillis = now, zone = zone)

    // ---- time of day ----

    @Test
    fun `what is eaten at this hour on most days is suggested`() {
        val history = (1L..5L).map { at(it, 8, 0, "פיתה", "קפה") }

        val suggestions = morning(history)

        assertEquals(listOf("פיתה", "קפה"), suggestions.map { it.name }.sorted().sorted())
        assertTrue(suggestions.all { it.days == 5 })
    }

    @Test
    fun `something eaten at a completely different hour is not suggested`() {
        val history = (1L..5L).map { at(it, 20, 0, "שווארמה") }

        assertTrue(morning(history).isEmpty())
    }

    @Test
    fun `one or two sightings are a coincidence, not a habit`() {
        val history = listOf(at(1, 8, 0, "קרואסון"), at(2, 8, 0, "קרואסון"))

        assertTrue(morning(history).isEmpty())
    }

    @Test
    fun `the window reaches either side of the hour asked about`() {
        // Breakfast at 06:30 and at 09:20 is the same meal; a fixed slot
        // boundary would cut it in half and find a pattern in neither.
        val history = listOf(
            at(1, 6, 30, "דייסה"), at(2, 9, 20, "דייסה"), at(3, 8, 0, "דייסה"),
        )

        assertEquals(listOf("דייסה"), morning(history).map { it.name })
    }

    @Test
    fun `a habit that stopped fades behind one that is current`() {
        val stale = (30L..40L).map { at(it, 8, 0, "קורנפלקס") }
        val fresh = (1L..3L).map { at(it, 8, 0, "שקשוקה") }

        val suggestions = morning(stale + fresh)

        assertEquals("שקשוקה", suggestions.first().name)
    }

    @Test
    fun `late night and early morning are close together, not a day apart`() {
        // 23:30 and 00:15 are 45 minutes apart. Without the wrap they would be
        // 23 hours apart and a late supper would never match itself.
        assertEquals(45, MealPatterns.circularDistance(23 * 60 + 30, 15))
        assertEquals(0, MealPatterns.circularDistance(0, 0))
        assertEquals(720, MealPatterns.circularDistance(0, 12 * 60))
    }

    @Test
    fun `no history suggests nothing rather than throwing`() {
        assertTrue(morning(emptyList()).isEmpty())
    }

    // ---- pairs ----

    @Test
    fun `what usually comes with a food is offered`() {
        val history = (1L..5L).map { at(it, 8, 0, "פיתה", "ביצה") }

        val together = MealPatterns.goesWith(history, "פיתה")

        assertEquals(listOf("ביצה"), together.map { it.name })
        assertEquals(1.0, together.first().weight, 1e-9)
    }

    @Test
    fun `a food is never suggested alongside itself`() {
        val history = (1L..5L).map { at(it, 8, 0, "קפה") }

        assertTrue(MealPatterns.goesWith(history, "קפה").isEmpty())
    }

    @Test
    fun `something already in the meal is not offered again`() {
        val history = (1L..5L).map { at(it, 8, 0, "פיתה", "ביצה", "קפה") }

        val together = MealPatterns.goesWith(history, "פיתה", exclude = setOf("ביצה"))

        assertEquals(listOf("קפה"), together.map { it.name })
    }

    @Test
    fun `a weak pairing is not offered`() {
        // Coffee appears with everything in this household; olives appeared once.
        val history = (1L..10L).map {
            if (it == 1L) at(it, 8, 0, "פיתה", "זיתים") else at(it, 8, 0, "פיתה", "קפה")
        }

        val together = MealPatterns.goesWith(history, "פיתה")

        assertEquals(listOf("קפה"), together.map { it.name })
    }

    @Test
    fun `too few occasions says nothing at all`() {
        val history = listOf(at(1, 8, 0, "פיתה", "ביצה"), at(2, 8, 0, "פיתה", "ביצה"))

        assertTrue(MealPatterns.goesWith(history, "פיתה").isEmpty())
    }

    @Test
    fun `suggestions read the way the food was typed`() {
        val history = (1L..4L).map { at(it, 8, 0, "פיתה", "קוטג' 5%") }

        val together = MealPatterns.goesWith(history, "פיתה")

        assertEquals("קוטג' 5%", together.first().name)
    }

    @Test
    fun `two calls do not contaminate each other`() {
        // The display map used to live on the object, which meant one call
        // could surface a food that was never in the list it was given.
        val breakfast = (1L..4L).map { at(it, 8, 0, "פיתה") }
        val dinner = (1L..4L).map { at(it, 20, 0, "אורז") }

        assertEquals(listOf("פיתה"), morning(breakfast).map { it.name })
        assertEquals(listOf("אורז"), MealPatterns.atTimeOfDay(dinner, 20 * 60, now, zone).map { it.name })
        assertEquals(listOf("פיתה"), morning(breakfast).map { it.name })
    }
}

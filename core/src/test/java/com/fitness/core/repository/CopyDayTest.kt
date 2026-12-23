package com.fitness.core.repository

import com.fitness.core.model.MealEntry
import com.fitness.core.model.MealItem
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

class CopyDayTest {

    private val zone = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 12, 23)

    private fun at(day: Int, hour: Int) =
        LocalDateTime.of(2026, 12, day, hour, 0).toInstant(zone).toEpochMilli()

    private fun entry(id: String, hour: Int, source: String = MealEntry.SOURCE_TEXT) = MealEntry(
        id = id,
        eatenAtMillis = at(22, hour),
        rawText = id,
        source = source,
        items = listOf(MealItem(name = id, calories = 100)),
    )

    @Test
    fun `a whole day keeps its hours but never lands in the future`() {
        val copies = copiesFor(listOf(entry("a", 8), entry("b", 20)), today, at(23, 12), zone = zone)

        assertEquals(listOf(at(23, 8), at(23, 12)), copies.map { it.eatenAtMillis })
        assertEquals(listOf("again-2026-12-23-a", "again-2026-12-23-b"), copies.map { it.id })
    }

    @Test
    fun `one meal is eaten now and has the same id as in the whole day`() {
        val copies = copiesFor(listOf(entry("a", 8), entry("b", 9)), today, at(23, 12), "b", zone)

        assertEquals(listOf("again-2026-12-23-b"), copies.map { it.id })
        assertEquals(at(23, 12), copies.single().eatenAtMillis)
    }

    @Test
    fun `copying a copy does not grow the id`() {
        val copies = copiesFor(listOf(entry("again-2026-12-22-a", 8)), today, at(23, 12), zone = zone)

        assertEquals("again-2026-12-23-a", copies.single().id)
    }

    @Test
    fun `rows still waiting for details are not copied`() {
        val waiting = entry("w", 8, MealEntry.SOURCE_NEEDS_INPUT)

        assertEquals(emptyList<MealEntry>(), copiesFor(listOf(waiting), today, at(23, 12), zone = zone))
    }
}

package com.fitness.core.repository

import com.fitness.core.model.MealEntry
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

private val COPY_PREFIX = Regex("^(again-\\d{4}-\\d{2}-\\d{2}-)+")

/**
 * "Like yesterday": yesterday's meals as they should be logged [today].
 *
 * With [onlyId] one meal is copied and counted as eaten now. Without it the
 * whole day is copied at the same hours, never later than [now].
 *
 * The new id is derived from the day and the source, so tapping twice (or the
 * watch resending) overwrites the same row instead of logging the food again.
 * Rows still waiting for details are left out — they have no numbers to copy.
 */
fun copiesFor(
    yesterday: List<MealEntry>,
    today: LocalDate,
    now: Long,
    onlyId: String? = null,
    zone: ZoneId = ZoneId.systemDefault(),
): List<MealEntry> = yesterday
    .filter { it.source != MealEntry.SOURCE_NEEDS_INPUT && it.items.isNotEmpty() }
    .filter { onlyId == null || it.id == onlyId }
    .map { entry ->
        val sameHour = LocalDateTime
            .of(today, Instant.ofEpochMilli(entry.eatenAtMillis).atZone(zone).toLocalTime())
            .atZone(zone).toInstant().toEpochMilli()
        entry.copy(
            id = "again-$today-${entry.id.replace(COPY_PREFIX, "")}",
            eatenAtMillis = if (onlyId != null) now else minOf(sameHour, now),
            source = MealEntry.SOURCE_SAVED,
            pendingWrite = false,
        )
    }

/** What a meal is called on a small screen. */
fun MealEntry.shortName(): String =
    items.map { it.name }.filter { it.isNotBlank() }.joinToString(", ").ifBlank { rawText }.take(60)

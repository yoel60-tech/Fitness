package com.fitness.core.repository

import com.fitness.core.model.MealEntry
import com.fitness.core.model.MealItem
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.pow

/** A food the history suggests, and how strongly. */
data class PatternSuggestion(
    val name: String,
    /** Higher is a stronger habit. Only meaningful against its own list. */
    val weight: Double,
    /** Distinct days this was seen — the evidence behind the suggestion. */
    val days: Int,
)

/**
 * What the household actually eats, and when.
 *
 * Built from the user's own logged entries on the device: no AI, no network, no
 * cost. The whole point is that a suggestion here replaces an API call rather
 * than adding one.
 *
 * Everything is a pure function over a window of entries so it can be tested
 * without Firestore, matching DayGrade and SavedListOrder.
 */
object MealPatterns {

    /** How far either side of the current time still counts as "this meal". */
    const val WINDOW_MINUTES = 90

    /** Below this it is a coincidence, not a habit. */
    const val MIN_DAYS = 3

    /** A pairing has to hold this often before it is worth offering. */
    const val MIN_CONFIDENCE = 0.4

    /**
     * Days after which a meal counts for half.
     *
     * Fourteen, matching what SavedListOrder already calls "lately". At three
     * weeks a food eaten eleven times last month still outranked one eaten
     * three times this week, which is the wrong answer for a suggestion: the
     * question is what to log next, not what was eaten most.
     */
    const val HALF_LIFE_DAYS = 14.0

    /**
     * What is usually eaten around [minuteOfDay].
     *
     * A rolling window rather than fixed meal slots: breakfast at 06:00 and at
     * 10:00 is the same meal, and a hard boundary at 09:00 would cut it in two
     * and then find no pattern in either half.
     *
     * Weighted by recency, so a cereal eaten daily last month but not this week
     * fades instead of holding the top spot forever.
     */
    fun atTimeOfDay(
        entries: List<MealEntry>,
        minuteOfDay: Int,
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
        limit: Int = 6,
    ): List<PatternSuggestion> {
        val weights = HashMap<String, Double>()
        val days = HashMap<String, MutableSet<String>>()
        // Local, not shared: an object-level cache here would leak every food
        // either person ever logged and let one user's spelling surface in the
        // other's suggestions.
        val display = HashMap<String, String>()

        for (entry in entries) {
            val at = Instant.ofEpochMilli(entry.eatenAtMillis).atZone(zone)
            val entryMinute = at.hour * 60 + at.minute
            if (circularDistance(entryMinute, minuteOfDay) > WINDOW_MINUTES) continue

            val ageDays = (nowMillis - entry.eatenAtMillis).toDouble() / DAY_MILLIS
            val recency = 0.5.pow(ageDays / HALF_LIFE_DAYS)
            val day = at.toLocalDate().toString()

            for (item in entry.items) {
                val name = item.name.trim()
                if (name.isEmpty()) continue
                val key = HebrewFoodText.normalize(name)
                weights[key] = (weights[key] ?: 0.0) + recency
                days.getOrPut(key) { mutableSetOf() }.add(day)
                display.putIfAbsent(key, name)
            }
        }

        return weights.entries
            .mapNotNull { (key, weight) ->
                val seen = days[key]?.size ?: 0
                if (seen < MIN_DAYS) return@mapNotNull null
                PatternSuggestion(display[key] ?: key, weight, seen)
            }
            .sortedWith(compareByDescending<PatternSuggestion> { it.weight }.thenBy { it.name })
            .take(limit)
    }

    /**
     * What usually accompanies [food].
     *
     * Confidence — how often Y appears given X — rather than a raw count. In a
     * two-person household almost everything co-occurs with coffee, so counting
     * pairs would suggest coffee alongside every food on the list. Confidence
     * asks the useful question instead: when this is eaten, what else is?
     */
    fun goesWith(
        entries: List<MealEntry>,
        food: String,
        exclude: Set<String> = emptySet(),
        limit: Int = 4,
    ): List<PatternSuggestion> {
        val needle = HebrewFoodText.normalize(food)
        if (needle.isEmpty()) return emptyList()

        val excluded = exclude.map { HebrewFoodText.normalize(it) }.toSet() + needle

        var occasions = 0
        val together = HashMap<String, Int>()
        val display = HashMap<String, String>()

        for (entry in entries) {
            val names = entry.items.map { HebrewFoodText.normalize(it.name) }
            if (needle !in names) continue
            occasions += 1
            for (item in entry.items) {
                val key = HebrewFoodText.normalize(item.name)
                if (key.isEmpty() || key in excluded) continue
                together[key] = (together[key] ?: 0) + 1
                display.putIfAbsent(key, item.name.trim())
            }
        }

        if (occasions < MIN_DAYS) return emptyList()

        return together.entries
            .map { (key, count) -> PatternSuggestion(display[key] ?: key, count.toDouble() / occasions, count) }
            .filter { it.weight >= MIN_CONFIDENCE }
            .sortedWith(compareByDescending<PatternSuggestion> { it.weight }.thenBy { it.name })
            .take(limit)
    }

    /**
     * Shortest distance between two times of day, in minutes.
     *
     * Circular, so 23:30 and 00:15 are 45 minutes apart rather than 23 hours —
     * without this a late supper would never match the same meal the next night.
     */
    internal fun circularDistance(a: Int, b: Int): Int {
        val direct = abs(a - b)
        return minOf(direct, MINUTES_PER_DAY - direct)
    }

    private const val MINUTES_PER_DAY = 24 * 60
    private const val DAY_MILLIS = 24 * 60 * 60 * 1000.0
}

/** A food eaten often enough to be worth saving, but not in the library. */
data class UnsavedFood(
    val name: String,
    val occurrences: Int,
    /** The most common way it was logged — what a saved entry should hold. */
    val quantity: Double,
    val unit: String,
    val calories: Int,
    val proteinG: Double,
    val carbsG: Double?,
    val fatG: Double?,
    val fiberG: Double?,
)

/**
 * Foods the household keeps eating and keeps paying the AI to re-read.
 *
 * Every one of these is a repeated estimate: the same food parsed again and
 * again, each time possibly landing on slightly different numbers. Saving it
 * once replaces all of that with one measurement — which is the whole point of
 * a library, and the reason this is worth surfacing rather than leaving the
 * user to notice on their own.
 *
 * The portion offered is the most frequent one, not the average: averaging two
 * genuinely different portions produces a third that was never eaten.
 */
fun unsavedFrequentFoods(
    entries: List<MealEntry>,
    savedNames: Set<String>,
    minOccurrences: Int = 3,
    limit: Int = 5,
): List<UnsavedFood> {
    val saved = savedNames.map { HebrewFoodText.normalize(it) }.toSet()
    val groups = HashMap<String, MutableList<MealItem>>()
    val display = HashMap<String, String>()

    for (entry in entries) {
        for (item in entry.items) {
            val name = item.name.trim()
            if (name.isEmpty()) continue
            val key = HebrewFoodText.normalize(name)
            if (key.isEmpty() || key in saved) continue
            groups.getOrPut(key) { mutableListOf() }.add(item)
            display.putIfAbsent(key, name)
        }
    }

    return groups.entries
        .filter { it.value.size >= minOccurrences }
        .mapNotNull { (key, items) ->
            // The portion actually logged most often, by calories — the same
            // dimension the backfill uses to tell two portions apart.
            val typical = items
                .groupBy { it.calories }
                .maxByOrNull { it.value.size }
                ?.value
                ?.firstOrNull()
                ?: return@mapNotNull null

            UnsavedFood(
                name = display[key] ?: key,
                occurrences = items.size,
                quantity = typical.quantity,
                unit = typical.unit,
                calories = typical.calories,
                proteinG = typical.proteinG,
                carbsG = typical.carbsG,
                fatG = typical.fatG,
                fiberG = typical.fiberG,
            )
        }
        .sortedWith(compareByDescending<UnsavedFood> { it.occurrences }.thenBy { it.name })
        .take(limit)
}

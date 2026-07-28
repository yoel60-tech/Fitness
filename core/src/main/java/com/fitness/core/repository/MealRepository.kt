package com.fitness.core.repository

import com.fitness.core.model.DailySummary
import com.fitness.core.model.MealEntry
import com.fitness.core.model.MealItem
import com.fitness.core.model.ParseMealResult
import com.fitness.core.model.ParseTurn
import com.fitness.core.remote.FirestoreDataSource
import com.fitness.core.util.DateTimes
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/**
 * Meals. Firestore serves reads from its local cache and queues writes itself,
 * so this class has no sync logic of its own — offline just works.
 */
class MealRepository(
    private val remote: FirestoreDataSource = FirestoreDataSource(),
) {

    // ---- reads ----

    fun observeDay(uid: String, date: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Flow<List<MealEntry>> =
        remote.observeEntriesBetween(
            uid,
            DateTimes.toEpochMillis(DateTimes.startOfDayIso(date, zone)),
            DateTimes.toEpochMillis(DateTimes.endOfDayIso(date, zone)),
        )

    fun observeDailySummary(
        uid: String,
        date: LocalDate,
        goals: Flow<Pair<Int?, Int?>>,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Flow<DailySummary> =
        combine(observeDay(uid, date, zone), goals) { entries, (calorieGoal, proteinGoal) ->
            DailySummary(
                date = date.toString(),
                calories = entries.sumOf { it.totalCalories },
                protein = roundOne(entries.sumOf { it.totalProteinG }),
                calorieGoal = calorieGoal,
                proteinGoal = proteinGoal,
            )
        }

    /** Daily buckets for the trend charts, oldest first, gaps filled with zeros. */
    fun observeDailyTotals(
        uid: String,
        from: LocalDate,
        to: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Flow<List<DailySummary>> =
        remote.observeEntriesBetween(
            uid,
            DateTimes.toEpochMillis(DateTimes.startOfDayIso(from, zone)),
            DateTimes.toEpochMillis(DateTimes.endOfDayIso(to, zone)),
        ).map { entries ->
            val byDay = entries.groupBy {
                DateTimes.localDate(DateTimes.toIso(it.eatenAtMillis), zone)
            }
            generateSequence(from) { day -> day.plusDays(1).takeIf { !it.isAfter(to) } }
                .map { day ->
                    val dayEntries = byDay[day.toString()].orEmpty()
                    DailySummary(
                        date = day.toString(),
                        calories = dayEntries.sumOf { it.totalCalories },
                        protein = roundOne(dayEntries.sumOf { it.totalProteinG }),
                        calorieGoal = null,
                        proteinGoal = null,
                    )
                }
                .toList()
        }

    suspend fun getEntry(uid: String, entryId: String): MealEntry? = remote.entry(uid, entryId)

    // ---- AI parsing ----

    suspend fun parse(text: String, history: List<ParseTurn> = emptyList()): ParseMealResult =
        remote.parseMeal(text, history)

    // ---- writes ----

    /**
     * Creates a new entry, or overwrites an existing one when [entryId] is given.
     * Totals are derived from the items so an edited row always adds up.
     */
    fun saveEntry(
        uid: String,
        eatenAtMillis: Long,
        rawText: String,
        items: List<MealItem>,
        source: String = MealEntry.SOURCE_TEXT,
        entryId: String = UUID.randomUUID().toString(),
    ): String {
        val entry = MealEntry(
            id = entryId,
            eatenAtMillis = eatenAtMillis,
            rawText = rawText,
            totalCalories = items.sumOf { it.calories },
            totalProteinG = roundOne(items.sumOf { it.proteinG }),
            source = source,
            items = items,
        )
        // Not awaited on purpose: offline this would never return, and the SDK
        // has already persisted the write locally by the time it returns.
        remote.upsertEntryOffline(uid, entry)
        return entryId
    }

    fun deleteEntry(uid: String, entryId: String) = remote.deleteEntry(uid, entryId)

    private fun roundOne(value: Double) = Math.round(value * 10) / 10.0
}

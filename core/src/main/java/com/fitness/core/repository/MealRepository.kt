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

    /**
     * Raw entries across a span of days, for anything that needs to look at
     * what was actually eaten rather than at a day's totals.
     */
    fun observeRange(
        uid: String,
        from: LocalDate,
        to: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Flow<List<MealEntry>> =
        remote.observeEntriesBetween(
            uid,
            DateTimes.toEpochMillis(DateTimes.startOfDayIso(from, zone)),
            DateTimes.toEpochMillis(DateTimes.endOfDayIso(to, zone)),
        )

    /**
     * Brings the days [from]..[to] up to date from the server, for when the
     * live listener has stopped hearing about meals written elsewhere (the
     * connector). Read only. Throws when the server could not be reached.
     */
    suspend fun syncFromServer(
        uid: String,
        from: LocalDate,
        to: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ) = remote.fetchEntriesFromServer(
        uid,
        DateTimes.toEpochMillis(DateTimes.startOfDayIso(from, zone)),
        DateTimes.toEpochMillis(DateTimes.endOfDayIso(to, zone)),
    )

    /** Restarts the server connection; see [FirestoreDataSource.reconnect]. */
    suspend fun reconnect() {
        remote.reconnect()
    }

    /**
     * One day's totals against the goal **that day** was lived under.
     *
     * Takes a timeline rather than the live goal pair: paging back to last
     * Tuesday and seeing today's target drawn over it is the same lie the
     * charts used to tell, and the day screen tells it more loudly because it
     * is one number filling the screen.
     */
    fun observeDailySummary(
        uid: String,
        date: LocalDate,
        goals: Flow<GoalTimeline>,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Flow<DailySummary> =
        combine(observeDay(uid, date, zone), goals) { entries, timeline ->
            val (calorieGoal, proteinGoal) = timeline.goalsOn(date.toString())
            val (carbGoal, fatGoal) = timeline.macroGoalsOn(date.toString())
            // Built from the day's items rather than from the stored entry
            // totals: coverage needs to know which items knew their figure,
            // and a stored total cannot say.
            val items = entries.flatMap { it.items }
            DailySummary(
                date = date.toString(),
                calories = entries.sumOf { it.totalCalories },
                protein = roundOne(entries.sumOf { it.totalProteinG }),
                calorieGoal = calorieGoal,
                proteinGoal = proteinGoal,
                carbs = items.carbsTotal(),
                fat = items.fatTotal(),
                fiber = items.fiberTotal(),
                carbGoal = carbGoal,
                fatGoal = fatGoal,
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

    /** Calories summed by hour of day (0..23) across the whole range. */
    fun observeHourlyTotals(
        uid: String,
        from: LocalDate,
        to: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Flow<Map<Int, Int>> =
        remote.observeEntriesBetween(
            uid,
            DateTimes.toEpochMillis(DateTimes.startOfDayIso(from, zone)),
            DateTimes.toEpochMillis(DateTimes.endOfDayIso(to, zone)),
        ).map { entries ->
            val byHour = entries.groupBy { DateTimes.hourOfDay(it.eatenAtMillis, zone) }
            (0..23).associateWith { hour -> byHour[hour].orEmpty().sumOf { it.totalCalories } }
        }

    /**
     * Average calories per weekday (1=Monday..7=Sunday), averaged only over
     * days that actually have entries — empty days would drag the average down.
     */
    fun observeWeekdayTotals(
        uid: String,
        from: LocalDate,
        to: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Flow<Map<Int, Double>> =
        remote.observeEntriesBetween(
            uid,
            DateTimes.toEpochMillis(DateTimes.startOfDayIso(from, zone)),
            DateTimes.toEpochMillis(DateTimes.endOfDayIso(to, zone)),
        ).map { entries ->
            val caloriesByDate = entries
                .groupBy { DateTimes.localDate(DateTimes.toIso(it.eatenAtMillis), zone) }
                .mapValues { (_, dayEntries) -> dayEntries.sumOf { it.totalCalories } }
            val byWeekday = caloriesByDate.entries.groupBy { LocalDate.parse(it.key).dayOfWeek.value }
            (1..7).associateWith { weekday ->
                val values = byWeekday[weekday].orEmpty().map { it.value }
                if (values.isEmpty()) 0.0 else values.average()
            }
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
            // Sum of what was known, or absent — never a zero standing in for
            // an unmeasured meal.
            totalCarbsG = items.knownSum { it.carbsG },
            totalFatG = items.knownSum { it.fatG },
            totalFiberG = items.knownSum { it.fiberG },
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

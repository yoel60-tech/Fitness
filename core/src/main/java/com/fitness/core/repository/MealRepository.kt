package com.fitness.core.repository

import android.content.Context
import com.fitness.core.local.FitnessDatabase
import com.fitness.core.local.MealEntryEntity
import com.fitness.core.local.MealItemEntity
import com.fitness.core.local.OutboxEntity
import com.fitness.core.model.DailySummary
import com.fitness.core.model.MealEntry
import com.fitness.core.model.MealEntryItem
import com.fitness.core.model.ParseMealResponse
import com.fitness.core.model.ParseTurn
import com.fitness.core.model.ParsedItem
import com.fitness.core.remote.RemoteDataSource
import com.fitness.core.remote.SupabaseProvider
import com.fitness.core.sync.DeleteEntryPayload
import com.fitness.core.sync.SyncScheduler
import com.fitness.core.sync.UpsertEntryPayload
import com.fitness.core.util.DateTimes
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/**
 * Local-first: the UI reads Room, writes go to Room *and* the outbox, and the
 * sync worker pushes them up. Client-generated UUIDs make the server upsert
 * idempotent, so a retried sync can't create duplicates.
 */
class MealRepository(
    private val context: Context,
    private val remote: RemoteDataSource = RemoteDataSource(),
    private val db: FitnessDatabase = FitnessDatabase.get(context),
) {
    private val mealDao = db.mealDao()
    private val outboxDao = db.outboxDao()
    private val json = SupabaseProvider.json

    // ---- reads ----

    fun observeDay(userId: String, date: LocalDate, zone: ZoneId = ZoneId.systemDefault()) =
        mealDao.observeEntriesBetween(
            userId,
            DateTimes.toEpochMillis(DateTimes.startOfDayIso(date, zone)),
            DateTimes.toEpochMillis(DateTimes.endOfDayIso(date, zone)),
        )

    fun observeDailySummary(
        userId: String,
        date: LocalDate,
        goals: Flow<Pair<Int?, Int?>>,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Flow<DailySummary> =
        combine(observeDay(userId, date, zone), goals) { entries, (calorieGoal, proteinGoal) ->
            DailySummary(
                date = date.toString(),
                calories = entries.sumOf { it.totalCalories },
                protein = entries.sumOf { it.totalProteinG },
                calorieGoal = calorieGoal,
                proteinGoal = proteinGoal,
            )
        }

    /** Daily buckets for the trend charts, oldest first. */
    fun observeDailyTotals(
        userId: String,
        from: LocalDate,
        to: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Flow<List<DailySummary>> =
        mealDao.observeTotalsBetween(
            userId,
            DateTimes.toEpochMillis(DateTimes.startOfDayIso(from, zone)),
            DateTimes.toEpochMillis(DateTimes.endOfDayIso(to, zone)),
        ).map { rows ->
            val byDay = rows.groupBy { DateTimes.localDate(DateTimes.toIso(it.eatenAtMillis), zone) }
            generateSequence(from) { day -> day.plusDays(1).takeIf { !it.isAfter(to) } }
                .map { day ->
                    val dayRows = byDay[day.toString()].orEmpty()
                    DailySummary(
                        date = day.toString(),
                        calories = dayRows.sumOf { it.totalCalories },
                        protein = dayRows.sumOf { it.totalProteinG },
                        calorieGoal = null,
                        proteinGoal = null,
                    )
                }
                .toList()
        }

    suspend fun itemsFor(entryId: String): List<MealItemEntity> = mealDao.getItems(entryId)

    suspend fun getEntry(entryId: String): MealEntryEntity? = mealDao.getEntry(entryId)

    // ---- AI parsing ----

    suspend fun parse(text: String, history: List<ParseTurn> = emptyList()): ParseMealResponse =
        remote.parseMeal(text, history)

    // ---- writes ----

    /**
     * Saves a new entry or overwrites an existing one. Pass [entryId] to edit;
     * omit it to create.
     */
    suspend fun saveEntry(
        userId: String,
        eatenAtIso: String,
        rawText: String?,
        items: List<ParsedItem>,
        source: String = "text",
        entryId: String = UUID.randomUUID().toString(),
    ): String {
        val entry = MealEntry(
            id = entryId,
            userId = userId,
            eatenAt = eatenAtIso,
            rawText = rawText,
            // Totals are derived here too, so an edited row always matches its items.
            totalCalories = items.sumOf { it.calories },
            totalProteinG = roundOne(items.sumOf { it.proteinG }),
            source = source,
        )
        val itemRows = items.map {
            MealEntryItem(
                id = UUID.randomUUID().toString(),
                entryId = entryId,
                name = it.name,
                quantity = it.quantity,
                unit = it.unit,
                calories = it.calories,
                proteinG = it.proteinG,
            )
        }

        mealDao.saveEntryWithItems(
            entry.toEntity(pendingSync = true),
            itemRows.map { it.toEntity() },
        )
        enqueue(OutboxEntity.OP_UPSERT_ENTRY, json.encodeToString(UpsertEntryPayload(entry, itemRows)))
        return entryId
    }

    suspend fun deleteEntry(entryId: String) {
        mealDao.markDeleted(entryId)
        enqueue(OutboxEntity.OP_DELETE_ENTRY, json.encodeToString(DeleteEntryPayload(entryId)))
    }

    // ---- refresh from server ----

    suspend fun refreshRange(userId: String, from: LocalDate, to: LocalDate, zone: ZoneId = ZoneId.systemDefault()) {
        val entries = remote.entriesBetween(
            userId,
            DateTimes.startOfDayIso(from, zone),
            DateTimes.endOfDayIso(to, zone),
        )
        val items = remote.itemsFor(entries.map { it.id })
        val itemsByEntry = items.groupBy { it.entryId }

        entries.forEach { entry ->
            // Don't clobber a local edit that hasn't been pushed yet.
            val local = mealDao.getEntry(entry.id)
            if (local?.pendingSync == true) return@forEach
            mealDao.saveEntryWithItems(
                entry.toEntity(pendingSync = false),
                itemsByEntry[entry.id].orEmpty().map { it.toEntity() },
            )
        }
    }

    private suspend fun enqueue(operation: String, payload: String) {
        outboxDao.enqueue(
            OutboxEntity(
                id = UUID.randomUUID().toString(),
                operation = operation,
                payload = payload,
                createdAtMillis = System.currentTimeMillis(),
            )
        )
        SyncScheduler.requestSync(context)
    }

    private fun roundOne(value: Double) = Math.round(value * 10) / 10.0
}

// ---- mapping ----

fun MealEntry.toEntity(pendingSync: Boolean) = MealEntryEntity(
    id = id,
    userId = userId,
    eatenAtMillis = DateTimes.toEpochMillis(eatenAt),
    rawText = rawText,
    totalCalories = totalCalories,
    totalProteinG = totalProteinG,
    source = source,
    pendingSync = pendingSync,
)

fun MealEntryItem.toEntity() = MealItemEntity(
    id = id,
    entryId = entryId,
    name = name,
    quantity = quantity,
    unit = unit,
    calories = calories,
    proteinG = proteinG,
)

fun MealItemEntity.toParsedItem() = ParsedItem(
    name = name,
    quantity = quantity ?: 1.0,
    unit = unit ?: "",
    calories = calories,
    proteinG = proteinG,
    confidence = 1.0,
)

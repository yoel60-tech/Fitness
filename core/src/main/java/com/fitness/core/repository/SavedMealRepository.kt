package com.fitness.core.repository

import android.content.Context
import com.fitness.core.local.FitnessDatabase
import com.fitness.core.local.OutboxEntity
import com.fitness.core.local.SavedMealEntity
import com.fitness.core.model.ParsedItem
import com.fitness.core.model.SavedMeal
import com.fitness.core.remote.RemoteDataSource
import com.fitness.core.remote.SupabaseProvider
import com.fitness.core.sync.DeleteSavedMealPayload
import com.fitness.core.sync.SyncScheduler
import com.fitness.core.sync.UpsertSavedMealPayload
import kotlinx.coroutines.flow.Flow
import java.util.UUID

/**
 * Saved meals — the one-tap list. A meal with isShared = true is visible to the
 * whole family (enforced by RLS, not here).
 */
class SavedMealRepository(
    private val context: Context,
    private val remote: RemoteDataSource = RemoteDataSource(),
    private val db: FitnessDatabase = FitnessDatabase.get(context),
) {
    private val dao = db.savedMealDao()
    private val outboxDao = db.outboxDao()
    private val json = SupabaseProvider.json

    fun observeAll(): Flow<List<SavedMealEntity>> = dao.observeAll()

    suspend fun findByBarcode(barcode: String): SavedMealEntity? = dao.findByBarcode(barcode)

    suspend fun get(id: String): SavedMealEntity? = dao.get(id)

    suspend fun save(
        ownerId: String,
        familyId: String?,
        name: String,
        calories: Int,
        proteinG: Double,
        isShared: Boolean,
        defaultQuantity: Double? = null,
        defaultUnit: String? = null,
        id: String = UUID.randomUUID().toString(),
        barcode: String? = null,
    ): String {
        val meal = SavedMeal(
            id = id,
            ownerId = ownerId,
            // A meal can only be shared into a family the user actually belongs to.
            familyId = familyId,
            name = name,
            isShared = isShared && familyId != null,
            calories = calories,
            proteinG = proteinG,
            defaultQuantity = defaultQuantity,
            defaultUnit = defaultUnit,
        )
        dao.upsert(meal.toEntity(barcode))
        enqueue(OutboxEntity.OP_UPSERT_SAVED_MEAL, json.encodeToString(UpsertSavedMealPayload(meal)))
        return id
    }

    suspend fun delete(id: String) {
        dao.delete(id)
        enqueue(OutboxEntity.OP_DELETE_SAVED_MEAL, json.encodeToString(DeleteSavedMealPayload(id)))
    }

    suspend fun refresh() {
        val meals = remote.savedMeals()
        dao.clear()
        dao.upsertAll(meals.map { it.toEntity(null) })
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
}

fun SavedMeal.toEntity(barcode: String?) = SavedMealEntity(
    id = id,
    ownerId = ownerId,
    familyId = familyId,
    name = name,
    isShared = isShared,
    calories = calories,
    proteinG = proteinG,
    defaultQuantity = defaultQuantity,
    defaultUnit = defaultUnit,
    barcode = barcode,
)

/** A saved meal added to the log becomes a single-item breakdown. */
fun SavedMealEntity.toParsedItem() = ParsedItem(
    name = name,
    quantity = defaultQuantity ?: 1.0,
    unit = defaultUnit ?: "מנה",
    calories = calories,
    proteinG = proteinG,
    confidence = 1.0,
)

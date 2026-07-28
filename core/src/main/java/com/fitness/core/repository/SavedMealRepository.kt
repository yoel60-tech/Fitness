package com.fitness.core.repository

import com.fitness.core.model.MealItem
import com.fitness.core.model.SavedMeal
import com.fitness.core.remote.FirestoreDataSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import java.util.UUID

/**
 * Saved meals — the one-tap list. They live under the family document; a meal
 * with isShared = true is visible to every member, enforced by the security
 * rules rather than here.
 */
class SavedMealRepository(
    private val remote: FirestoreDataSource = FirestoreDataSource(),
) {

    fun observeAll(familyId: String?, uid: String): Flow<List<SavedMeal>> =
        if (familyId == null) flowOf(emptyList())
        else remote.observeSavedMeals(familyId, uid)

    suspend fun get(familyId: String, id: String): SavedMeal? = remote.savedMeal(familyId, id)

    suspend fun findByBarcode(familyId: String, barcode: String): SavedMeal? =
        remote.findSavedMealByBarcode(familyId, barcode)

    fun save(
        familyId: String,
        ownerId: String,
        name: String,
        calories: Int,
        proteinG: Double,
        isShared: Boolean,
        defaultQuantity: Double? = null,
        defaultUnit: String? = null,
        barcode: String? = null,
        id: String = UUID.randomUUID().toString(),
    ): String {
        remote.upsertSavedMeal(
            familyId,
            SavedMeal(
                id = id,
                ownerId = ownerId,
                name = name,
                isShared = isShared,
                calories = calories,
                proteinG = proteinG,
                defaultQuantity = defaultQuantity,
                defaultUnit = defaultUnit,
                barcode = barcode,
            ),
        )
        return id
    }

    fun delete(familyId: String, id: String) = remote.deleteSavedMeal(familyId, id)
}

/** A saved meal added to the log becomes a single-item breakdown. */
fun SavedMeal.toMealItem() = MealItem(
    name = name,
    quantity = defaultQuantity ?: 1.0,
    unit = defaultUnit ?: "מנה",
    calories = calories,
    proteinG = proteinG,
    confidence = 1.0,
)

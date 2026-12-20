package com.fitness.core.repository

import com.fitness.core.model.MealItem
import com.fitness.core.model.SavedItem
import com.fitness.core.remote.FirestoreDataSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import java.util.UUID

/**
 * Saved items — ingredient-level, reusable pieces of a meal (a "פיתה", not a
 * whole meal). Lives under the family document and is shared with the whole
 * family, same as saved meals.
 */
class SavedItemRepository(
    private val remote: FirestoreDataSource = FirestoreDataSource(),
) {

    fun observeAll(familyId: String?, uid: String): Flow<List<SavedItem>> =
        if (familyId == null) flowOf(emptyList())
        else remote.observeSavedItems(familyId, uid)

    suspend fun get(familyId: String, id: String): SavedItem? = remote.savedItem(familyId, id)

    fun save(
        familyId: String,
        ownerId: String,
        name: String,
        calories: Int,
        proteinG: Double,
        carbsG: Double? = null,
        fatG: Double? = null,
        fiberG: Double? = null,
        category: String? = null,
        defaultQuantity: Double? = null,
        defaultUnit: String? = null,
        id: String = UUID.randomUUID().toString(),
        isNew: Boolean = true,
    ): String {
        remote.upsertSavedItem(
            familyId,
            SavedItem(
                id = id,
                ownerId = ownerId,
                name = name,
                calories = calories,
                proteinG = proteinG,
                carbsG = carbsG,
                fatG = fatG,
                fiberG = fiberG,
                category = category,
                defaultQuantity = defaultQuantity,
                defaultUnit = defaultUnit,
            ),
            isNew = isNew,
        )
        return id
    }

    /** Counts one logging of this item, which is what orders the saved list. */
    /** Holds this at the top of one person's home screen, or lets it go. */
    fun setPinned(familyId: String, id: String, uid: String, pinned: Boolean) =
        remote.setSavedItemPinned(familyId, id, uid, pinned)

    fun recordUse(familyId: String, id: String) = remote.recordSavedItemUse(familyId, id)

    fun delete(familyId: String, id: String) = remote.deleteSavedItem(familyId, id)
}

/** A saved item added to a meal becomes a single-item breakdown. */
fun SavedItem.toMealItem() = MealItem(
    name = name,
    quantity = defaultQuantity ?: 1.0,
    unit = defaultUnit ?: "יחידה",
    calories = calories,
    proteinG = proteinG,
    carbsG = carbsG,
    fatG = fatG,
    fiberG = fiberG,
    confidence = 1.0,
)

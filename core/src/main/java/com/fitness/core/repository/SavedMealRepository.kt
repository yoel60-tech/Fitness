package com.fitness.core.repository

import com.fitness.core.model.MealItem
import com.fitness.core.model.SavedMeal
import com.fitness.core.remote.FirestoreDataSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import java.util.UUID

/**
 * Saved meals — the one-tap list. They live under the family document and are
 * visible to, and editable by, every member: there is no per-meal ownership to
 * respect, only family membership, which the security rules enforce.
 */
class SavedMealRepository(
    private val remote: FirestoreDataSource = FirestoreDataSource(),
) {

    fun observeAll(familyId: String?, uid: String): Flow<List<SavedMeal>> =
        if (familyId == null) flowOf(emptyList())
        else remote.observeSavedMeals(familyId, uid)

    suspend fun get(familyId: String, id: String): SavedMeal? = remote.savedMeal(familyId, id)

    /**
     * Finds the meal a scanned code refers to.
     *
     * Two kinds of code end up here. A product's own EAN-13 is stored in
     * [SavedMeal.barcode] and found by the query. A QR this app generated
     * carries the document id instead — the share dialog has always encoded
     * that — so a miss falls back to reading it as an id. Without the fallback
     * the app could not scan the very codes it prints.
     */
    suspend fun findByBarcode(familyId: String, barcode: String): SavedMeal? =
        remote.findSavedMealByBarcode(familyId, barcode)
            ?: runCatching { get(familyId, barcode) }.getOrNull()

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
        barcode: String? = null,
        id: String = UUID.randomUUID().toString(),
        isNew: Boolean = true,
    ): String {
        remote.upsertSavedMeal(
            familyId,
            SavedMeal(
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
                barcode = barcode,
            ),
            isNew = isNew,
        )
        return id
    }

    /** Counts one logging of this meal, which is what orders the quick-add row. */
    /** Holds this at the top of one person's home screen, or lets it go. */
    fun setPinned(familyId: String, id: String, uid: String, pinned: Boolean) =
        remote.setSavedMealPinned(familyId, id, uid, pinned)

    fun recordUse(familyId: String, id: String) = remote.recordSavedMealUse(familyId, id)

    fun delete(familyId: String, id: String) = remote.deleteSavedMeal(familyId, id)
}

/** A saved meal added to the log becomes a single-item breakdown. */
fun SavedMeal.toMealItem() = MealItem(
    name = name,
    quantity = defaultQuantity ?: 1.0,
    unit = defaultUnit ?: "מנה",
    calories = calories,
    proteinG = proteinG,
    carbsG = carbsG,
    fatG = fatG,
    fiberG = fiberG,
    confidence = 1.0,
)

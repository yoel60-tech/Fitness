package com.fitness.core.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Local mirror of the server data. The app always reads from here, so the daily
 * screen and the saved-meal list work with no network; the outbox pushes changes
 * up when connectivity returns.
 */

@Entity(tableName = "meal_entries", indices = [Index("eatenAtMillis")])
data class MealEntryEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val eatenAtMillis: Long,
    val rawText: String?,
    val totalCalories: Int,
    val totalProteinG: Double,
    val source: String,
    /** True while the row still has unsynced local changes. */
    val pendingSync: Boolean = false,
    val deleted: Boolean = false,
)

@Entity(tableName = "meal_items", indices = [Index("entryId")])
data class MealItemEntity(
    @PrimaryKey val id: String,
    val entryId: String,
    val name: String,
    val quantity: Double?,
    val unit: String?,
    val calories: Int,
    val proteinG: Double,
)

@Entity(tableName = "saved_meals")
data class SavedMealEntity(
    @PrimaryKey val id: String,
    val ownerId: String,
    val familyId: String?,
    val name: String,
    val isShared: Boolean,
    val calories: Int,
    val proteinG: Double,
    val defaultQuantity: Double?,
    val defaultUnit: String?,
    val barcode: String? = null,
)

@Entity(tableName = "profiles")
data class ProfileEntity(
    @PrimaryKey val id: String,
    val familyId: String?,
    val displayName: String?,
    val dailyCalorieGoal: Int?,
    val dailyProteinGoal: Int?,
)

/**
 * One pending write per row. `payload` is JSON so a single table covers every
 * operation type without a migration each time we add one.
 */
@Entity(tableName = "outbox")
data class OutboxEntity(
    @PrimaryKey val id: String,
    val operation: String,
    val payload: String,
    val createdAtMillis: Long,
    val attempts: Int = 0,
) {
    companion object {
        const val OP_UPSERT_ENTRY = "upsert_entry"
        const val OP_DELETE_ENTRY = "delete_entry"
        const val OP_UPSERT_SAVED_MEAL = "upsert_saved_meal"
        const val OP_DELETE_SAVED_MEAL = "delete_saved_meal"
        const val OP_UPDATE_GOALS = "update_goals"
        /** Free text captured offline; parsed by the AI once we're back online. */
        const val OP_PARSE_PENDING = "parse_pending"
    }
}

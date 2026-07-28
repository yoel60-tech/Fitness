package com.fitness.core.sync

import com.fitness.core.model.MealEntry
import com.fitness.core.model.MealEntryItem
import com.fitness.core.model.SavedMeal
import kotlinx.serialization.Serializable

/** JSON bodies stored in the outbox table, one per operation type. */

@Serializable
data class UpsertEntryPayload(
    val entry: MealEntry,
    val items: List<MealEntryItem>,
)

@Serializable
data class DeleteEntryPayload(val entryId: String)

@Serializable
data class UpsertSavedMealPayload(val meal: SavedMeal)

@Serializable
data class DeleteSavedMealPayload(val id: String)

@Serializable
data class UpdateGoalsPayload(
    val userId: String,
    val calorieGoal: Int?,
    val proteinGoal: Int?,
)

/**
 * Free text the user entered with no connection. It can't be parsed offline, so
 * it waits here and is sent to the AI when the network is back.
 */
@Serializable
data class PendingParsePayload(
    val localEntryId: String,
    val text: String,
    val eatenAtIso: String,
)

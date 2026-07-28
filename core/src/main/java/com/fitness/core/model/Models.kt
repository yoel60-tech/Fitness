package com.fitness.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Network/domain models. Timestamps are ISO-8601 strings so we don't depend on a
 * particular date library at the wire boundary; the app converts with java.time.
 */

@Serializable
data class Profile(
    val id: String,
    @SerialName("family_id") val familyId: String? = null,
    @SerialName("display_name") val displayName: String? = null,
    @SerialName("daily_calorie_goal") val dailyCalorieGoal: Int? = null,
    @SerialName("daily_protein_goal") val dailyProteinGoal: Int? = null,
)

@Serializable
data class Family(
    val id: String,
    val name: String,
)

enum class MealSource {
    @SerialName("text") TEXT,
    @SerialName("saved") SAVED,
    @SerialName("barcode") BARCODE,
}

@Serializable
data class MealEntry(
    val id: String,
    @SerialName("user_id") val userId: String,
    /** When the food was eaten — set by the user, which is what makes late entry work. */
    @SerialName("eaten_at") val eatenAt: String,
    @SerialName("raw_text") val rawText: String? = null,
    @SerialName("total_calories") val totalCalories: Int,
    @SerialName("total_protein_g") val totalProteinG: Double,
    val source: String = "text",
)

@Serializable
data class MealEntryItem(
    val id: String,
    @SerialName("entry_id") val entryId: String,
    val name: String,
    val quantity: Double? = null,
    val unit: String? = null,
    val calories: Int,
    @SerialName("protein_g") val proteinG: Double,
)

/** An entry plus its breakdown — what the edit screen works with. */
data class MealEntryWithItems(
    val entry: MealEntry,
    val items: List<MealEntryItem>,
)

@Serializable
data class SavedMeal(
    val id: String,
    @SerialName("owner_id") val ownerId: String,
    @SerialName("family_id") val familyId: String? = null,
    val name: String,
    @SerialName("is_shared") val isShared: Boolean = false,
    val calories: Int,
    @SerialName("protein_g") val proteinG: Double,
    @SerialName("default_quantity") val defaultQuantity: Double? = null,
    @SerialName("default_unit") val defaultUnit: String? = null,
)

/** Consumed vs goal for one calendar day. */
data class DailySummary(
    val date: String,
    val calories: Int,
    val protein: Double,
    val calorieGoal: Int?,
    val proteinGoal: Int?,
) {
    val caloriesRemaining: Int? get() = calorieGoal?.minus(calories)
    val proteinRemaining: Double? get() = proteinGoal?.minus(protein)

    /** 0f..1f, clamped — drives the progress rings on the phone and the watch. */
    val calorieProgress: Float
        get() = calorieGoal?.takeIf { it > 0 }?.let {
            (calories.toFloat() / it).coerceIn(0f, 1f)
        } ?: 0f

    val proteinProgress: Float
        get() = proteinGoal?.takeIf { it > 0 }?.let {
            (protein.toFloat() / it).coerceIn(0f, 1f)
        } ?: 0f

    companion object {
        fun empty(date: String) = DailySummary(date, 0, 0.0, null, null)
    }
}

// ---- parse-meal Edge Function contract ----

@Serializable
data class ParseMealRequest(
    val text: String,
    val history: List<ParseTurn> = emptyList(),
)

@Serializable
data class ParseTurn(
    val role: String,
    val content: String,
)

@Serializable
data class ParsedItem(
    val name: String,
    val quantity: Double,
    val unit: String,
    val calories: Int,
    @SerialName("protein_g") val proteinG: Double,
    val confidence: Double,
)

@Serializable
data class ParseMealResponse(
    val status: String,
    val question: String = "",
    val items: List<ParsedItem> = emptyList(),
    @SerialName("total_calories") val totalCalories: Int = 0,
    @SerialName("total_protein_g") val totalProteinG: Double = 0.0,
    val notes: String = "",
    @SerialName("low_confidence") val lowConfidence: Boolean = false,
) {
    val needsClarification: Boolean get() = status == "needs_clarification"
}

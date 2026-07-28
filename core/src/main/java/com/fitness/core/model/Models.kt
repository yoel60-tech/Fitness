package com.fitness.core.model

/**
 * Plain Kotlin models. Firestore mapping is done by hand in FirestoreDataSource
 * rather than by annotation, so what's read and written is explicit.
 */

data class Profile(
    val id: String = "",
    val familyId: String? = null,
    val displayName: String? = null,
    val dailyCalorieGoal: Int? = null,
    val dailyProteinGoal: Int? = null,
)

data class MealItem(
    val name: String = "",
    val quantity: Double = 1.0,
    val unit: String = "",
    val calories: Int = 0,
    val proteinG: Double = 0.0,
    /** 0..1 from the model; 1.0 for anything the user typed or picked. */
    val confidence: Double = 1.0,
)

/**
 * One logged meal. `items` is embedded rather than a subcollection — the
 * breakdown is always read and written together with its entry.
 */
data class MealEntry(
    val id: String = "",
    /** When the food was eaten, chosen by the user — this is what makes late entry work. */
    val eatenAtMillis: Long = 0L,
    val rawText: String = "",
    val totalCalories: Int = 0,
    val totalProteinG: Double = 0.0,
    val source: String = SOURCE_TEXT,
    val items: List<MealItem> = emptyList(),
    /** True while Firestore still has this write queued locally. */
    val pendingWrite: Boolean = false,
) {
    companion object {
        const val SOURCE_TEXT = "text"
        const val SOURCE_SAVED = "saved"
        const val SOURCE_BARCODE = "barcode"
    }
}

data class SavedMeal(
    val id: String = "",
    val ownerId: String = "",
    val name: String = "",
    val isShared: Boolean = false,
    val calories: Int = 0,
    val proteinG: Double = 0.0,
    val defaultQuantity: Double? = null,
    val defaultUnit: String? = null,
    val barcode: String? = null,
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

// ---- parseMeal callable contract ----

data class ParseTurn(val role: String, val content: String)

data class ParseMealResult(
    val status: String,
    val question: String = "",
    val items: List<MealItem> = emptyList(),
    val totalCalories: Int = 0,
    val totalProteinG: Double = 0.0,
    val notes: String = "",
    val lowConfidence: Boolean = false,
) {
    val needsClarification: Boolean get() = status == "needs_clarification"
}

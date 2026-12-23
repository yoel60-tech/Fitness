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
    // Body data — optional, used only to estimate resting calories burned
    // (BMR) when Health Connect has no reading of its own. Never used for
    // anything else, and the app works fully without any of it.
    val weightKg: Double? = null,
    val heightCm: Int? = null,
    val birthYear: Int? = null,
    val sex: String? = null,
    val dailyCarbGoal: Int? = null,
    val dailyFatGoal: Int? = null,
) {
    companion object {
        const val SEX_MALE = "male"
        const val SEX_FEMALE = "female"
    }
}

data class MealItem(
    val name: String = "",
    val quantity: Double = 1.0,
    val unit: String = "",
    val calories: Int = 0,
    val proteinG: Double = 0.0,
    /**
     * Nullable, and 0.0 is NOT the same as null. Black coffee genuinely has no
     * carbohydrate, and a meal logged before this shipped simply has no figure;
     * collapsing the two would make a day that is nine-tenths unmeasured look
     * exactly like a day that was measured and came to very little.
     */
    val carbsG: Double? = null,
    val fatG: Double? = null,
    val fiberG: Double? = null,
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
    /** Sum of the items that carried a figure, or null when none did. */
    val totalCarbsG: Double? = null,
    val totalFatG: Double? = null,
    val totalFiberG: Double? = null,
    val source: String = SOURCE_TEXT,
    val items: List<MealItem> = emptyList(),
    /** True while Firestore still has this write queued locally. */
    val pendingWrite: Boolean = false,
) {
    companion object {
        const val SOURCE_TEXT = "text"
        const val SOURCE_SAVED = "saved"
        const val SOURCE_BARCODE = "barcode"
        const val SOURCE_PHOTO = "photo"

        /**
         * Dictated from the watch, but the model needed more detail than was
         * said. The words are kept so nothing is lost; the numbers are still
         * missing and the row has to be opened on the phone to finish it.
         */
        const val SOURCE_NEEDS_INPUT = "needs_input"
    }
}

/**
 * What ordering a saved list by how much it actually gets used needs to know.
 * Implemented by both saved types so the ranking lives in one place.
 */
interface SavedEntry {
    val name: String
    val useCount: Int
    val lastUsedAtMillis: Long
    /**
     * Who has pinned this to their own home screen.
     *
     * A list rather than a flag because the saved list is shared and the tops
     * of the two home screens are not: what Riki keeps at hand has no reason
     * to take up room on Yoel's screen.
     */
    val pinnedBy: List<String>
    /** When it was first saved — what "newest" is ordered by. */
    val createdAtMillis: Long

    /** Whether [uid] keeps this at the top of their own home screen. */
    fun isPinnedBy(uid: String): Boolean = uid.isNotEmpty() && uid in pinnedBy
}

/**
 * A saved meal or item flattened into the one thing the home screen offers:
 * something you can log in a tap.
 *
 * The two saved types stay separate everywhere else because they are matched
 * by different rules, but the home screen's question — "what do we eat a lot?"
 * — has no reason to care which collection an answer came from.
 */
data class QuickAddEntry(
    val id: String,
    override val name: String,
    val calories: Int,
    val proteinG: Double,
    val carbsG: Double? = null,
    val fatG: Double? = null,
    val fiberG: Double? = null,
    /** False for a saved item, which logs as a one-item meal. */
    val isMeal: Boolean,
    override val useCount: Int = 0,
    override val lastUsedAtMillis: Long = 0L,
    override val pinnedBy: List<String> = emptyList(),
    override val createdAtMillis: Long = 0L,
) : SavedEntry

data class SavedMeal(
    val id: String = "",
    val ownerId: String = "",
    override val name: String = "",
    val calories: Int = 0,
    val proteinG: Double = 0.0,
    val carbsG: Double? = null,
    val fatG: Double? = null,
    val fiberG: Double? = null,
    /**
     * Which shelf this sits on, or null for "not filed yet".
     *
     * Null rather than a default value so nothing has to be migrated: every
     * document that already exists is already correct, and an unfiled entry
     * simply shows under the catch-all.
     */
    val category: String? = null,
    val defaultQuantity: Double? = null,
    val defaultUnit: String? = null,
    /**
     * How many [defaultUnit] one foreign unit is, keyed by that unit.
     *
     * A cup of watermelon is 150 g and a cup of rice is 185; the ratio belongs
     * to the food, not to the units, which is why this is a field here rather
     * than a table somewhere central. Learned once from the AI and then never
     * asked again — by either person, since the library is shared.
     */
    val unitConversions: Map<String, Double> = emptyMap(),
    val barcode: String? = null,
    /** How many times this was logged — orders the quick-add row. */
    override val useCount: Int = 0,
    /** Breaks ties between equally-used entries in favour of the recent one. */
    override val lastUsedAtMillis: Long = 0L,
    /** See [SavedEntry.pinnedBy]. */
    override val pinnedBy: List<String> = emptyList(),
    override val createdAtMillis: Long = 0L,
) : SavedEntry

/**
 * A single reusable ingredient-level item — "פיתה", not a whole meal.
 *
 * Deliberately its own type rather than a `kind` flag on [SavedMeal]: a saved
 * meal is matched against the *entire* typed text (see `SavedMealMatcher`),
 * while a saved item is recognised *embedded inside* a longer sentence and
 * subtracted from what gets sent to the AI (see `SavedItemExtractor`). Mixing
 * those two matching rules into one collection would mean branching on the
 * flag everywhere either is used.
 */
data class SavedItem(
    val id: String = "",
    val ownerId: String = "",
    override val name: String = "",
    val calories: Int = 0,
    val proteinG: Double = 0.0,
    val carbsG: Double? = null,
    val fatG: Double? = null,
    val fiberG: Double? = null,
    /**
     * Which shelf this sits on, or null for "not filed yet".
     *
     * Null rather than a default value so nothing has to be migrated: every
     * document that already exists is already correct, and an unfiled entry
     * simply shows under the catch-all.
     */
    val category: String? = null,
    val defaultQuantity: Double? = null,
    val defaultUnit: String? = null,
    /**
     * How many [defaultUnit] one foreign unit is, keyed by that unit.
     *
     * A cup of watermelon is 150 g and a cup of rice is 185; the ratio belongs
     * to the food, not to the units, which is why this is a field here rather
     * than a table somewhere central. Learned once from the AI and then never
     * asked again — by either person, since the library is shared.
     */
    val unitConversions: Map<String, Double> = emptyMap(),
    /** How many times this was logged — orders the saved-items list. */
    override val useCount: Int = 0,
    /** Breaks ties between equally-used entries in favour of the recent one. */
    override val lastUsedAtMillis: Long = 0L,
    /** See [SavedEntry.pinnedBy]. */
    override val pinnedBy: List<String> = emptyList(),
    override val createdAtMillis: Long = 0L,
) : SavedEntry

/**
 * A goal the user set, and the date it started applying.
 *
 * Goals used to be read live off the profile and applied to every day ever
 * logged, so raising today's target silently redrew the whole history as if
 * that target had always been in force. A day is now measured against the goal
 * that was actually in effect when it was lived.
 *
 * Days older than the earliest record fall back to the current profile goal —
 * that is exactly the old behaviour, so nothing already logged changes meaning.
 */
data class GoalRecord(
    /** ISO date (yyyy-MM-dd) this goal started applying, inclusive. */
    val effectiveFrom: String = "",
    val calorieGoal: Int? = null,
    val proteinGoal: Int? = null,
    val carbGoal: Int? = null,
    val fatGoal: Int? = null,
)

/**
 * One macro summed over a set of items, plus how much of that set actually
 * knew its own number.
 *
 * Coverage is weighted by CALORIES rather than by item count: a 40-kcal
 * cucumber with no carbohydrate figure barely dents a 2,000-kcal day, while a
 * 600-kcal shawarma with none wrecks the total. Counting rows would rate those
 * two the same and quietly present a number that is mostly guesswork as a fact.
 */
data class MacroTotal(
    /** Grams, summed over the items that carried a value. */
    val grams: Double = 0.0,
    /** Calories belonging to the items that carried a value. */
    val coveredCalories: Int = 0,
    /** Calories of every item considered, known or not. */
    val totalCalories: Int = 0,
) {
    val coverage: Float
        get() = if (totalCalories <= 0) 0f else coveredCalories.toFloat() / totalCalories

    /** Nothing in this set knew its figure — show a dash, not a zero. */
    val isUnknown: Boolean get() = coveredCalories == 0

    /** Some of it is known. The number is real but incomplete, and must say so. */
    val isPartial: Boolean get() = !isUnknown && coverage < COMPLETE_FLOOR

    companion object {
        const val COMPLETE_FLOOR = 0.95f
        val EMPTY = MacroTotal()
    }
}

/** Consumed vs goal for one calendar day. */
data class DailySummary(
    val date: String,
    val calories: Int,
    val protein: Double,
    val calorieGoal: Int?,
    val proteinGoal: Int?,
    // Appended, and they must stay appended: this class is constructed
    // positionally in WearSync, WidgetSummaryStore and wear/SummaryStore.
    val carbs: MacroTotal = MacroTotal.EMPTY,
    val fat: MacroTotal = MacroTotal.EMPTY,
    val fiber: MacroTotal = MacroTotal.EMPTY,
    val carbGoal: Int? = null,
    val fatGoal: Int? = null,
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

/**
 * One weekly body measurement, taken on a Friday.
 *
 * Friday because that is when it actually gets done, and pinning the series to
 * one weekday is what makes week-to-week comparable — a Tuesday reading next
 * to a Saturday one is two different states of the same body, and the
 * difference between them says more about the fortnight than about progress.
 *
 * Every field is optional, and independently so. Someone who only ever steps on
 * a scale should not be stopped by five tape-measure fields, and a week where
 * only the waist got measured is a real week, not a broken record.
 */
data class BodyMeasurement(
    /** ISO date (yyyy-MM-dd) of the Friday — also the document id, as in [GoalRecord]. */
    val date: String = "",
    val weightKg: Double? = null,
    val waistCm: Double? = null,
    val bellyCm: Double? = null,
    val chestCm: Double? = null,
    val thighCm: Double? = null,
    val armCm: Double? = null,
    val recordedAtMillis: Long = 0L,
) {
    val values: List<Double>
        get() = listOfNotNull(weightKg, waistCm, bellyCm, chestCm, thighCm, armCm)

    /** A record where nothing was filled in — saved only by accident, worth deleting. */
    val isEmpty: Boolean get() = values.isEmpty()
}

/**
 * The measurable quantities, in the order they are shown.
 *
 * An enum rather than six named accessors because the form, the chart selector
 * and the history row all want to iterate them, and adding a seventh should be
 * one line rather than four.
 */
enum class MeasurementField(
    /** Matches the Firestore field name and [BodyMeasurement] property. */
    val id: String,
    val label: String,
    val unit: String,
) {
    WEIGHT("weightKg", "משקל", "ק\"ג"),
    WAIST("waistCm", "מותניים", "ס\"מ"),
    BELLY("bellyCm", "בטן", "ס\"מ"),
    CHEST("chestCm", "חזה", "ס\"מ"),
    THIGH("thighCm", "ירך", "ס\"מ"),
    ARM("armCm", "זרוע", "ס\"מ");

    fun of(measurement: BodyMeasurement): Double? = when (this) {
        WEIGHT -> measurement.weightKg
        WAIST -> measurement.waistCm
        BELLY -> measurement.bellyCm
        CHEST -> measurement.chestCm
        THIGH -> measurement.thighCm
        ARM -> measurement.armCm
    }

    fun set(measurement: BodyMeasurement, value: Double?): BodyMeasurement = when (this) {
        WEIGHT -> measurement.copy(weightKg = value)
        WAIST -> measurement.copy(waistCm = value)
        BELLY -> measurement.copy(bellyCm = value)
        CHEST -> measurement.copy(chestCm = value)
        THIGH -> measurement.copy(thighCm = value)
        ARM -> measurement.copy(armCm = value)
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
    val totalCarbsG: Double = 0.0,
    val totalFatG: Double = 0.0,
    val totalFiberG: Double = 0.0,
    val notes: String = "",
    val lowConfidence: Boolean = false,
) {
    val needsClarification: Boolean get() = status == "needs_clarification"
}

package com.fitness.core.repository

import com.fitness.core.model.MealItem

/** What a typed line, matched to a saved food, works out to. */
sealed interface Portion {

    /** Everything needed was known, offline and free. */
    data class Resolved(val item: MealItem) : Portion

    /**
     * The line named a unit the saved food is not measured in, and nothing has
     * taught us the ratio yet.
     *
     * [factor] is what has to be learned: how many [savedUnit] one [typedUnit]
     * is. Asked once, then stored on the food so the household never pays for
     * the same question twice.
     */
    data class NeedsConversion(
        val food: String,
        val typedUnit: String,
        val savedUnit: String,
        val typedQuantity: Double,
    ) : Portion
}

/**
 * Turns "what was picked" plus "what was typed" into a diary row.
 *
 * The rule the whole screen is built on: **the pick says which food, the text
 * says how much.** Watermelon saved at 100 g must not force 100 g onto someone
 * who ate 50 — the saved entry is a measurement of the food, not a decision
 * about the portion.
 */
object PortionResolver {

    /**
     * @param savedQuantity the amount the saved figures were measured for.
     * @param conversions how many [savedUnit] one foreign unit is, keyed by the
     *   canonical foreign unit — see [Portion.NeedsConversion].
     */
    fun resolve(
        name: String,
        calories: Int,
        proteinG: Double,
        savedQuantity: Double?,
        savedUnit: String?,
        typedQuantity: Double?,
        typedUnit: String?,
        conversions: Map<String, Double> = emptyMap(),
    ): Portion {
        val base = (savedQuantity ?: 1.0).takeIf { it > 0.0 } ?: 1.0
        val unit = savedUnit ?: typedUnit ?: DEFAULT_UNIT

        // Nothing typed — the saved measurement is the answer, unchanged.
        if (typedQuantity == null) {
            return Portion.Resolved(
                MealItem(name, base, unit, calories, proteinG, confidence = 1.0),
            )
        }

        val sameUnit = typedUnit == null || FoodUnits.sameUnit(typedUnit, unit)
        if (sameUnit) {
            return Portion.Resolved(scaled(name, unit, calories, proteinG, typedQuantity / base, typedQuantity))
        }

        val canonical = FoodUnits.canonical(typedUnit)
        val factor = conversions[canonical]
            ?: return Portion.NeedsConversion(name, canonical, unit, typedQuantity)

        // A cup of watermelon is 150 g; two cups against a 100 g measurement is
        // three times the saved figures. The row is labelled in the unit the
        // user typed, because that is the portion they actually ate.
        val inSavedUnits = typedQuantity * factor
        return Portion.Resolved(
            scaled(name, canonical, calories, proteinG, inSavedUnits / base, typedQuantity),
        )
    }

    private fun scaled(
        name: String,
        unit: String,
        calories: Int,
        proteinG: Double,
        ratio: Double,
        quantity: Double,
    ) = MealItem(
        name = name,
        quantity = quantity,
        unit = unit,
        calories = Math.round(calories * ratio).toInt(),
        proteinG = Math.round(proteinG * ratio * 10) / 10.0,
        confidence = 1.0,
    )

    private const val DEFAULT_UNIT = "יחידה"
}

package com.fitness.core.repository

import com.fitness.core.model.MacroTotal
import com.fitness.core.model.MealItem

/**
 * Summing macros across items while keeping "unknown" apart from zero.
 *
 * Coverage is always derived from the items and never stored, so there is
 * exactly one definition of how complete a figure is. A stored copy would go
 * stale the first time a meal was edited, and a stale coverage is worse than
 * none — it would claim confidence in a number that had since changed.
 */

/** Sum of the values that were known, or null when none of them were. */
fun List<MealItem>.knownSum(of: (MealItem) -> Double?): Double? {
    val known = mapNotNull(of)
    if (known.isEmpty()) return null
    return Math.round(known.sum() * 10) / 10.0
}

fun List<MealItem>.macroTotal(of: (MealItem) -> Double?): MacroTotal {
    var grams = 0.0
    var covered = 0
    var total = 0
    for (item in this) {
        total += item.calories
        val value = of(item) ?: continue
        grams += value
        covered += item.calories
    }
    return MacroTotal(
        grams = Math.round(grams * 10) / 10.0,
        coveredCalories = covered,
        totalCalories = total,
    )
}

fun List<MealItem>.carbsTotal(): MacroTotal = macroTotal { it.carbsG }

fun List<MealItem>.fatTotal(): MacroTotal = macroTotal { it.fatG }

fun List<MealItem>.fiberTotal(): MacroTotal = macroTotal { it.fiberG }

/** Adds up several per-meal totals into one for the day. */
fun List<MacroTotal>.merge(): MacroTotal = MacroTotal(
    grams = Math.round(sumOf { it.grams } * 10) / 10.0,
    coveredCalories = sumOf { it.coveredCalories },
    totalCalories = sumOf { it.totalCalories },
)

/**
 * The sum, but only when every item knew its figure.
 *
 * For a saved meal rather than a diary row: a diary total can honestly say "so
 * far, of what was measured", because the day's coverage is shown beside it. A
 * saved meal carries no such caveat — it becomes the measurement — so a partial
 * sum stored there would silently understate it every time it is logged again.
 */
fun List<MealItem>.knownSumIfComplete(of: (MealItem) -> Double?): Double? {
    if (isEmpty() || any { of(it) == null }) return null
    return Math.round(sumOf { of(it)!! } * 10) / 10.0
}

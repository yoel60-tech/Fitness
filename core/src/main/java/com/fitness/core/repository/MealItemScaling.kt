package com.fitness.core.repository

import com.fitness.core.model.MealItem

/**
 * Re-derives an item's calories and protein for a new quantity.
 *
 * [anchor] is the item as it was *before* the user started editing the
 * quantity — not the item as currently displayed. That distinction is the
 * whole point: `calories` is an `Int` and the quantity field reports every
 * keystroke, so scaling from the current value would round on each one.
 * Changing 100 to 150 by clearing the field and retyping it walks through
 * 100 → 10 → 1 → 15 → 150, and five roundings of 130 kcal land on 150 instead
 * of 195. Anchoring makes every intermediate keystroke a single exact
 * computation from a fixed starting point.
 *
 * A non-positive anchor quantity has no ratio to offer — and dividing by it
 * would put NaN or Infinity into the totals and, from there, into Firestore.
 * In that case only the quantity moves.
 */
fun MealItem.scaledTo(anchor: MealItem, newQuantity: Double): MealItem {
    val quantity = newQuantity.coerceAtLeast(0.0)
    if (anchor.quantity <= 0.0) return copy(quantity = quantity)

    val ratio = quantity / anchor.quantity
    return copy(
        quantity = quantity,
        calories = Math.round(anchor.calories * ratio).toInt(),
        proteinG = Math.round(anchor.proteinG * ratio * 10) / 10.0,
        // Scaled where known, still unknown where it was — a portion change
        // cannot turn a missing figure into a measured one.
        carbsG = anchor.carbsG?.let { Math.round(it * ratio * 10) / 10.0 },
        fatG = anchor.fatG?.let { Math.round(it * ratio * 10) / 10.0 },
        fiberG = anchor.fiberG?.let { Math.round(it * ratio * 10) / 10.0 },
    )
}

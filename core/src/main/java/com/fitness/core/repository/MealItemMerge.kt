package com.fitness.core.repository

import com.fitness.core.model.MealItem

/**
 * Folds what was recognised from the saved lists together with what the AI
 * returned, keeping one row per food.
 *
 * Both halves can name the same thing. Someone writes "אבטיח 60 גרם", the
 * watermelon is recognised from the saved items and the leftover text goes to
 * Claude, which asks what the 60 grams was; answering "אבטיח" makes it return
 * a watermelon of its own — and the meal ends up with two.
 *
 * The exact half wins every collision on purpose: a saved item's numbers were
 * measured by the household, the AI's were guessed from a name.
 */
fun mergeMealItems(exact: List<MealItem>, estimated: List<MealItem>): List<MealItem> {
    if (exact.isEmpty() || estimated.isEmpty()) return exact + estimated

    val taken = exact.map { HebrewFoodText.normalize(it.name) }.filter { it.isNotEmpty() }.toSet()
    return exact + estimated.filterNot { HebrewFoodText.normalize(it.name) in taken }
}

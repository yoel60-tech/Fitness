package com.fitness.core.repository

import com.fitness.core.model.MealItem

/**
 * A saved document that was recognised while a meal was being composed.
 *
 * Carries the name as it stood at match time, because that is the only thread
 * back to the document once the row is a plain [MealItem] — entries store the
 * food, not which saved record it came from, and changing that would rewrite
 * the shape of every entry ever written.
 */
data class SavedUse(
    val id: String,
    /** Meals and items are different collections; the id alone is ambiguous. */
    val isMeal: Boolean,
    val name: String,
)

/**
 * Which recognised documents actually made it into the meal being saved.
 *
 * Counting at match time was the obvious approach and the wrong one: the
 * preview exists precisely so the user can delete a row the matcher got wrong,
 * and a use recorded before that happens ranks the home screen around food
 * nobody ate. Counting at save time means the count follows what was logged.
 *
 * Matching is by normalised name, the same rule [MealItemMerge] uses to decide
 * two rows are the same food, so the two can never disagree. It fails in the
 * safe direction: a row the user renamed by hand stops counting, which delays
 * a band. The opposite failure — counting food that was never eaten — would
 * quietly corrupt the ordering the whole home screen is built on.
 *
 * A food logged twice in one meal counts once. This is an occasion, not a
 * portion count: two coffees at breakfast say the same thing about the habit
 * as one does.
 */
fun resolveSavedUses(items: List<MealItem>, candidates: List<SavedUse>): List<SavedUse> {
    if (items.isEmpty() || candidates.isEmpty()) return emptyList()

    val present = items.mapTo(HashSet()) { HebrewFoodText.normalize(it.name) }
    val counted = HashSet<String>()

    return candidates.filter { use ->
        HebrewFoodText.normalize(use.name) in present && counted.add("${use.isMeal}:${use.id}")
    }
}

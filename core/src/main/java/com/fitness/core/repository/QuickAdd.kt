package com.fitness.core.repository

import com.fitness.core.model.MealItem
import com.fitness.core.model.QuickAddEntry
import com.fitness.core.model.SavedItem
import com.fitness.core.model.SavedMeal

/**
 * Flattens the two saved types into the one shape the home screen's one-tap
 * row needs. See [QuickAddEntry] for why the distinction is dropped here and
 * nowhere else.
 */
fun SavedMeal.asQuickAdd() = QuickAddEntry(
    id = id,
    name = name,
    calories = calories,
    proteinG = proteinG,
    isMeal = true,
    useCount = useCount,
    lastUsedAtMillis = lastUsedAtMillis,
    pinnedBy = pinnedBy,
    createdAtMillis = createdAtMillis,
)

fun SavedItem.asQuickAdd() = QuickAddEntry(
    id = id,
    name = name,
    calories = calories,
    proteinG = proteinG,
    isMeal = false,
    useCount = useCount,
    lastUsedAtMillis = lastUsedAtMillis,
    pinnedBy = pinnedBy,
    createdAtMillis = createdAtMillis,
)

/**
 * One tap logs it as it stands. An item becomes a one-item meal rather than
 * opening the composer: this row exists for speed, and the snackbar's undo is
 * what makes logging straight away safe.
 */
fun QuickAddEntry.toMealItem() = MealItem(
    name = name,
    quantity = 1.0,
    unit = if (isMeal) "מנה" else "יחידה",
    calories = calories,
    proteinG = proteinG,
    carbsG = carbsG,
    fatG = fatG,
    fiberG = fiberG,
    confidence = 1.0,
)

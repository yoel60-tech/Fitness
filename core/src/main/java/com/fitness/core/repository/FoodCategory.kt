package com.fitness.core.repository

import com.fitness.core.model.SavedEntry

/**
 * A coarse shelf for a saved food.
 *
 * Ten fixed values rather than free-form tags. The library is meant to grow to
 * a few hundred entries so the AI is rarely needed, and at that size the thing
 * that breaks is finding anything — but free tags break differently and worse:
 * two people inventing labels separately end up with "חלבי", "מוצרי חלב" and
 * "חלב" as three shelves holding the same food.
 *
 * Assignment is manual and optional. Nothing is auto-classified, because a
 * wrong shelf is more annoying than no shelf, and an entry with no category
 * simply appears under [UNSORTED] — which is why this needs no migration at
 * all: every document that already exists is already correct.
 */
enum class FoodCategory(val id: String, val label: String) {
    PROTEIN("protein", "בשר ודגים"),
    DAIRY("dairy", "חלבי"),
    CARBS("carbs", "פחמימות"),
    VEGETABLES("vegetables", "ירקות"),
    FRUIT("fruit", "פירות"),
    SNACKS("snacks", "חטיפים"),
    DRINKS("drinks", "משקאות"),
    SPREADS("spreads", "ממרחים ורטבים"),
    COOKED("cooked", "מנות מבושלות"),
    UNSORTED("unsorted", "ללא קטגוריה");

    companion object {
        fun byId(id: String?): FoodCategory =
            entries.firstOrNull { it.id == id } ?: UNSORTED

        /**
         * The categories worth showing as filters, in a fixed order.
         *
         * Only ones that actually hold something: a filter row offering nine
         * empty shelves is longer than the list it is meant to shorten.
         * [UNSORTED] comes last and only when it has members, so it reads as
         * "the rest" rather than as a category anyone chose.
         */
        fun present(categories: List<String?>): List<FoodCategory> {
            val used = categories.map { byId(it) }.toSet()
            return entries.filter { it != UNSORTED && it in used } +
                listOfNotNull(UNSORTED.takeIf { it in used })
        }
    }
}

/** Filters a saved list to one shelf, or leaves it alone when nothing is picked. */
fun <T : SavedEntry> List<T>.inCategory(
    category: FoodCategory?,
    categoryOf: (T) -> String?,
): List<T> {
    if (category == null) return this
    return filter { FoodCategory.byId(categoryOf(it)) == category }
}

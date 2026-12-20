package com.fitness.core.repository

import com.fitness.core.model.MealItem
import com.fitness.core.model.SavedMeal

/** A saved meal recognised in free text, with how many portions were asked for. */
data class SavedMealMatch(
    val meal: SavedMeal,
    val quantity: Double,
)

/**
 * Recognises a saved meal inside free-form Hebrew, so a meal the family has
 * already measured can be logged without paying for — and without second
 * guessing it with — a Claude call.
 *
 * Deliberately conservative. Anything ambiguous returns null and the caller
 * falls through to the AI: a wrong match writes wrong numbers into the diary,
 * which is a worse outcome than one more parse.
 */
object SavedMealMatcher {

    // A minimum name length used to guard against "תה" matching inside "מתה".
    // Whole-word matching rules that out structurally, and the guard was
    // blocking legitimate short names — so it is gone rather than kept as
    // dead weight.

    /** Words people put around a meal name that carry no meaning for matching. */
    private val FILLERS = setOf(
        "אכלתי", "אכלנו", "אכל", "אכלה",
        "שתיתי", "שתינו", "שתה", "שתתה",
        "לקחתי", "לקחנו",
        "היום", "עכשיו", "עוד", "גם", "של",
        "בבוקר", "בצהריים", "בערב", "בלילה",
    )

    fun match(text: String, meals: List<SavedMeal>): SavedMealMatch? {
        if (meals.isEmpty()) return null

        val (quantity, spoken) = splitQuantity(normalize(text))
        if (spoken.isEmpty()) return null

        val named = meals.map { it to normalize(it.name) }.filter { it.second.isNotEmpty() }

        // Exact first. Only if nothing matches exactly do we consider substrings.
        named.filter { it.second == spoken }
            .singleMeal()
            ?.let { return SavedMealMatch(it, quantity) }

        // "שייק חלבון" should find the meal called exactly that, not the shorter
        // "שייק" it also contains — so the longest name wins, and a tie between
        // two equally long names is treated as ambiguous.
        val spokenTokens = spoken.split(" ").filter { it.isNotEmpty() }
        named.filter { (_, name) ->
            spokenTokens.containsName(name.split(" ").filter { it.isNotEmpty() })
        }
            .longestName()
            .singleMeal()
            ?.let { return SavedMealMatch(it, quantity) }

        return null
    }

    /**
     * Every word of the saved name appears here, in order and as whole words.
     *
     * Deliberately one-directional. The reverse — letting a saved name that
     * merely *contains* the typed text match — meant typing "אורז" selected a
     * saved "דפי אורז", and [longestName] then actively preferred the longer,
     * more wrong answer. A fragment of a name is a different food, not that
     * food.
     *
     * Whole words rather than raw substrings for the same reason: "אורז" is a
     * substring of "מאורז" but has nothing to do with it.
     */
    private fun List<String>.containsName(name: List<String>): Boolean {
        if (name.isEmpty() || name.size > size) return false
        return (0..size - name.size).any { start ->
            name.indices.all { i ->
                HebrewFoodText.tokenMatches(this[start + i], name[i], allowVav = i == 0)
            }
        }
    }

    private fun List<Pair<SavedMeal, String>>.longestName(): List<Pair<SavedMeal, String>> {
        val longest = maxOfOrNull { it.second.length } ?: return emptyList()
        return filter { it.second.length == longest }
    }

    /** Ambiguity is a non-answer: two candidates mean we don't actually know. */
    private fun List<Pair<SavedMeal, String>>.singleMeal(): SavedMeal? =
        singleOrNull()?.first

    private fun normalize(raw: String): String = HebrewFoodText.normalize(raw)

    /**
     * Peels a leading count off the text — digits ("2 שייק") or a Hebrew number
     * word ("שתי מנות") — and drops the filler words around it.
     */
    private fun splitQuantity(normalized: String): Pair<Double, String> {
        var tokens = normalized.split(" ").filter { it.isNotEmpty() }

        tokens = tokens.dropWhile { it in FILLERS }
        tokens = tokens.dropLastWhile { it in FILLERS }

        var quantity = 1.0
        val head = tokens.firstOrNull()
        if (head != null) {
            HebrewFoodText.quantityFor(head)?.let {
                quantity = it
                tokens = tokens.drop(1)
            }
        }

        // "2 של שייק חלבון" — fillers can also sit between count and name.
        tokens = tokens.dropWhile { it in FILLERS }

        return quantity to tokens.joinToString(" ")
    }
}

/** The matched meal as a diary item, scaled by how many portions were said. */
fun SavedMealMatch.toMealItem(): MealItem = MealItem(
    name = meal.name,
    quantity = (meal.defaultQuantity ?: 1.0) * quantity,
    unit = meal.defaultUnit ?: "מנה",
    calories = Math.round(meal.calories * quantity).toInt(),
    proteinG = Math.round(meal.proteinG * quantity * 10) / 10.0,
    carbsG = meal.carbsG?.let { Math.round(it * quantity * 10) / 10.0 },
    fatG = meal.fatG?.let { Math.round(it * quantity * 10) / 10.0 },
    fiberG = meal.fiberG?.let { Math.round(it * quantity * 10) / 10.0 },
    confidence = 1.0,
)

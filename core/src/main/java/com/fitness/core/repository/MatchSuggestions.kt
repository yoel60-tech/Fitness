package com.fitness.core.repository

import com.fitness.core.model.MealItem
import com.fitness.core.model.SavedMeal
import com.fitness.core.model.SavedItem

/** Something already saved that the typed text might have meant. */
data class MatchSuggestion(
    val label: String,
    val calories: Int,
    val proteinG: Double,
    /** What gets logged if the user accepts this one. */
    val item: MealItem,
    /** The document behind the suggestion, so accepting it can count as a use. */
    val savedId: String = "",
    val isMeal: Boolean = false,
)

/**
 * Near misses — things the user named only part of.
 *
 * [SavedMealMatcher] and [SavedItemExtractor] both refuse to match a fragment
 * of a saved name, because letting "אורז" select a saved "נאמס דפי אורז" put
 * the wrong food in the diary. That strictness is right for a decision made
 * *for* the user, but it throws away a useful observation: there is something
 * saved that looks related. So the same fragment logic lives here instead, as
 * a question rather than an answer.
 *
 * Deliberately one-sided against [SavedMealMatcher]: this looks for saved names
 * that *contain* what was typed. The opposite direction (typed text containing
 * the whole saved name) is a real match and never reaches here.
 */
object MatchSuggestions {

    private const val MAX_SUGGESTIONS = 6

    fun forText(
        text: String,
        savedMeals: List<SavedMeal>,
        savedItems: List<SavedItem>,
    ): List<MatchSuggestion> {
        val (amount, spoken) = splitAmount(text)

        // Numbers and unit words are dropped before anything is offered. They
        // name no food, and leaving them in meant typing "180 גרם" suggested
        // every saved item whose name happened to contain "גרם" — a weight was
        // enough to pick a food.
        val typed = spoken.split(" ")
            .filter { it.isNotEmpty() && !HebrewFoodText.isMeasurement(it) }
        if (typed.isEmpty()) return emptyList()

        val fromItems = savedItems.mapNotNull { saved ->
            val name = tokensOf(saved.name)
            if (!name.startsOrContains(typed)) return@mapNotNull null
            val match = SavedItemMatch(saved, amount)
            val item = match.toMealItem()
            MatchSuggestion(saved.name, item.calories, item.proteinG, item, saved.id, isMeal = false)
        }

        val fromMeals = savedMeals.mapNotNull { saved ->
            val name = tokensOf(saved.name)
            if (!name.startsOrContains(typed)) return@mapNotNull null
            // A meal's number is portions, so no number written means one.
            val item = SavedMealMatch(saved, amount ?: 1.0).toMealItem()
            MatchSuggestion(saved.name, item.calories, item.proteinG, item, saved.id, isMeal = true)
        }

        // Items first: they are the finer-grained thing, and someone typing a
        // fragment is usually after an ingredient rather than a whole dish.
        return (fromItems + fromMeals)
            .distinctBy { it.label }
            .sortedBy { it.label.length }
            .take(MAX_SUGGESTIONS)
    }

    private fun tokensOf(name: String) =
        HebrewFoodText.normalize(name).split(" ").filter { it.isNotEmpty() }

    /** [typed] appears in this name, in order and as whole words. */
    private fun List<String>.startsOrContains(typed: List<String>): Boolean {
        // A name no longer than what was typed is either a real match or an
        // unrelated word — neither is a suggestion.
        if (typed.size >= size) return false
        return (0..size - typed.size).any { start ->
            typed.indices.all { i ->
                HebrewFoodText.tokenMatches(typed[i], this[start + i], allowVav = i == 0)
            }
        }
    }

    /** Splits a leading count off, mirroring how a real match reads one. */
    private fun splitAmount(text: String): Pair<Double?, String> {
        val tokens = HebrewFoodText.normalize(text).split(" ").filter { it.isNotEmpty() }
        val head = tokens.firstOrNull() ?: return null to ""
        val amount = HebrewFoodText.quantityFor(head) ?: return null to tokens.joinToString(" ")
        return amount to tokens.drop(1).joinToString(" ")
    }
}

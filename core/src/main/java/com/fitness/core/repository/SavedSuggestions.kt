package com.fitness.core.repository

import com.fitness.core.model.SavedEntry
import com.fitness.core.model.SavedItem
import com.fitness.core.model.SavedMeal

/** A saved food offered while the user is still typing. */
data class SavedSuggestion(
    val id: String,
    val isMeal: Boolean,
    val name: String,
    val calories: Int,
    val proteinG: Double,
    val defaultQuantity: Double?,
    val defaultUnit: String?,
)

/**
 * What the household has already measured, offered as you type.
 *
 * The point is not convenience — it is cost. Every food picked from here is a
 * meal logged from numbers the family measured once, with no AI call and no
 * estimate that disagrees with the same food logged yesterday. The more of the
 * library that gets used this way, the less the app needs the network at all.
 *
 * Deliberately prefix-first rather than a fuzzy search. Someone typing "אב"
 * expects אבוקדו and אבטיח, in that order of obviousness; a contains-match
 * would also offer "סלט עם אבוקדו" and bury both.
 */
object SavedSuggestions {

    const val LIMIT = 6

    /** Below this every saved name matches and the list is noise, not help. */
    private const val MIN_QUERY = 1

    fun forQuery(
        query: String,
        meals: List<SavedMeal>,
        items: List<SavedItem>,
        limit: Int = LIMIT,
    ): List<SavedSuggestion> {
        val needle = HebrewFoodText.normalize(query)
        if (needle.length < MIN_QUERY) return emptyList()

        // Items before meals at equal rank: someone typing a fragment is
        // usually after an ingredient rather than a whole dish, the same
        // reasoning MatchSuggestions already applies.
        val candidates: List<Pair<SavedSuggestion, SavedEntry>> =
            items.map { it.asSuggestion() to it } + meals.map { it.asSuggestion() to it }

        return candidates
            .mapNotNull { (suggestion, entry) ->
                val rank = rank(HebrewFoodText.normalize(suggestion.name), needle)
                    ?: return@mapNotNull null
                Triple(suggestion, rank, entry)
            }
            .sortedWith(
                compareBy<Triple<SavedSuggestion, Int, SavedEntry>> { it.second }
                    // Within a rank, what the household actually eats comes
                    // first — the same ordering the home screen uses, so the
                    // top suggestion is usually the one already at hand there.
                    .thenByDescending { it.third.useCount }
                    .thenByDescending { it.third.lastUsedAtMillis }
                    .thenBy { it.first.name.length }
                    .thenBy { it.first.name },
            )
            .map { it.first }
            .distinctBy { "${it.isMeal}:${it.id}" }
            .take(limit)
    }

    /**
     * Whether two typed names refer to the same food.
     *
     * Public because :app needs the comparison and [HebrewFoodText] is internal
     * to this module — the normalisation rule has to be the same on both sides
     * of that wall or a pick would go stale the moment it was made.
     */
    fun sameName(a: String, b: String): Boolean =
        HebrewFoodText.normalize(a) == HebrewFoodText.normalize(b)

    /**
     * Whether [text] still opens with [name] — a pick that survived more
     * typing, told apart from one that was actually edited away.
     *
     * Normalised the same way [sameName] is, so an apostrophe or a percent
     * sign spelled slightly differently on one side cannot make an intact
     * pick look stale. Used instead of re-parsing the whole line and checking
     * that it still reduces to exactly [name]: that check goes through
     * [ItemLineParser.parse], which reads a bare trailing number as part of
     * an unknown food's name — and once a food is picked, a number typed
     * after it is never a rename, only an amount.
     */
    fun startsWithName(text: String, name: String): Boolean {
        val normalizedName = HebrewFoodText.normalize(name)
        return normalizedName.isNotEmpty() && HebrewFoodText.normalize(text).startsWith(normalizedName)
    }

    /**
     * The form two food names are compared by.
     *
     * Public for the same reason [sameName] is: :app needs to key a map by it
     * and HebrewFoodText is internal to this module.
     */
    fun sameNameKey(name: String): String = HebrewFoodText.normalize(name)

    /**
     * Lower is a better match: the whole name starting with what was typed
     * beats a later word starting with it, which beats a bare appearance.
     */
    private fun rank(name: String, needle: String): Int? {
        if (name.startsWith(needle)) return 0
        val words = name.split(" ")
        if (words.drop(1).any { it.startsWith(needle) }) return 1
        // Kept, but last: "קוטג" should still find "גבינת קוטג 5%".
        if (name.contains(needle)) return 2
        return null
    }

    private fun SavedItem.asSuggestion() = SavedSuggestion(
        id = id,
        isMeal = false,
        name = name,
        calories = calories,
        proteinG = proteinG,
        defaultQuantity = defaultQuantity,
        defaultUnit = defaultUnit,
    )

    private fun SavedMeal.asSuggestion() = SavedSuggestion(
        id = id,
        isMeal = true,
        name = name,
        calories = calories,
        proteinG = proteinG,
        defaultQuantity = defaultQuantity,
        defaultUnit = defaultUnit,
    )
}

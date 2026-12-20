package com.fitness.core.repository

import com.fitness.core.model.MealItem
import com.fitness.core.model.SavedItem

/**
 * One saved item recognised inside a longer sentence.
 *
 * [amount] is expressed in the item's *own* unit — "200 גרם אורז" is 200 for an
 * item based on 100 grams, and "2 ביצים" is 2 for an item based on 1 unit. One
 * rule covers both kinds. `null` means no number was written at all, which is
 * not the same as 1: it means one whole base portion, whatever that base is.
 */
data class SavedItemMatch(
    val item: SavedItem,
    val amount: Double?,
)

/** What [SavedItemExtractor.extract] found, and what's left to send to the AI. */
data class SavedItemExtraction(
    val items: List<SavedItemMatch>,
    /** Empty when every word of the input was accounted for by a saved item. */
    val remainder: String,
) {
    val hasRemainder: Boolean get() = remainder.isNotBlank()
}

/**
 * Finds saved items *embedded* inside a longer sentence — "פיתה עם חומוס וסלט"
 * should recognise "פיתה" without needing the rest of the sentence to also be a
 * saved item. This is different from [SavedMealMatcher], which only matches
 * when a saved meal accounts for the *entire* text.
 *
 * Works on whitespace tokens rather than character offsets: mapping a
 * normalized-string match back to a position in the original text is exactly
 * the kind of off-by-one hazard worth avoiding, and food names and quantity
 * words are always whole words in Hebrew anyway. The remainder is rebuilt from
 * the original (not normalized) tokens, so what reaches Claude still reads as
 * natural text rather than a stripped-down version of it.
 *
 * As conservative as [SavedMealMatcher]: two saved items that normalize to the
 * same name are an unresolvable tie at that position, so neither is taken —
 * the words stay in the remainder for the AI to interpret instead of a
 * possibly-wrong guess landing in the diary.
 */
object SavedItemExtractor {

    /**
     * The entry point for typed and dictated meals: commas separate items, and
     * each one is checked against the saved items on its own.
     *
     * Per segment, in order:
     *  1. Does the whole segment (minus a leading count like "חצי" or "2") name
     *     a saved item? This is the contract the user can rely on.
     *  2. If not, scan *within* that segment for an embedded saved item, so
     *     "פיתה עם חומוס" still works when nobody typed a comma.
     *  3. Whatever is still unaccounted for goes to the AI — all segments
     *     joined back into one request, not one request each.
     *
     * Splitting happens on the raw text because [HebrewFoodText.normalize]
     * strips punctuation, commas included.
     */
    fun extractBySegments(text: String, savedItems: List<SavedItem>): SavedItemExtraction {
        if (savedItems.isEmpty()) return SavedItemExtraction(emptyList(), text)

        val named = savedItems
            .map { it to HebrewFoodText.normalize(it.name).split(" ").filter { t -> t.isNotEmpty() } }
            .filter { it.second.isNotEmpty() }
        if (named.isEmpty()) return SavedItemExtraction(emptyList(), text)

        val matches = mutableListOf<SavedItemMatch>()
        val leftovers = mutableListOf<String>()

        text.split(",").forEach { rawSegment ->
            val segment = rawSegment.trim()
            if (segment.isEmpty()) return@forEach

            matchWholeSegment(segment, named)?.let {
                matches += it
                return@forEach
            }

            // Fall back to the embedded scan, scoped to this segment only.
            val inner = extract(segment, savedItems)
            matches += inner.items
            if (inner.remainder.isNotBlank()) leftovers += inner.remainder
        }

        return SavedItemExtraction(matches, leftovers.joinToString(", "))
    }

    /**
     * The segment names exactly one saved item, optionally preceded by a count.
     * Null when nothing matches, or when two saved items answer to the same
     * name — an unresolvable tie is not an answer.
     */
    private fun matchWholeSegment(
        segment: String,
        named: List<Pair<SavedItem, List<String>>>,
    ): SavedItemMatch? {
        var tokens = HebrewFoodText.normalize(segment).split(" ").filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return null

        var amount: Double? = null
        HebrewFoodText.quantityFor(tokens.first())?.let {
            amount = it
            tokens = tokens.drop(1)
        }
        if (tokens.isEmpty()) return null

        // "200 גרם אורז" — the unit word sits between the number and the name.
        // Only drop it when it is this item's own unit, so an unrelated word is
        // never silently swallowed.
        val matching = named.filter { (item, name) ->
            sliceMatches(tokens, name) || sliceMatches(tokens.dropUnitOf(item), name)
        }
        return matching.singleOrNull()?.let { SavedItemMatch(it.first, amount) }
    }

    /** Drops a leading token that is [item]'s unit of measure, if present. */
    private fun List<String>.dropUnitOf(item: SavedItem): List<String> {
        val unit = item.defaultUnit?.let { HebrewFoodText.normalize(it) } ?: return this
        if (unit.isBlank() || size < 2) return this
        return if (first() == unit) drop(1) else this
    }

    fun extract(text: String, savedItems: List<SavedItem>): SavedItemExtraction {
        if (savedItems.isEmpty()) return SavedItemExtraction(emptyList(), text)

        val originalTokens = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (originalTokens.isEmpty()) return SavedItemExtraction(emptyList(), text)

        val normalizedTokens = originalTokens.map { HebrewFoodText.normalize(it) }

        val candidates = savedItems
            .map { it to HebrewFoodText.normalize(it.name).split(" ").filter { t -> t.isNotEmpty() } }
            .filter { it.second.isNotEmpty() }
        if (candidates.isEmpty()) return SavedItemExtraction(emptyList(), text)

        val matches = mutableListOf<SavedItemMatch>()
        val consumed = BooleanArray(originalTokens.size)

        var i = 0
        while (i < normalizedTokens.size) {
            val found = matchAt(i, normalizedTokens, candidates)
            if (found == null) {
                i += 1
                continue
            }
            val (item, length) = found

            // A number right before the match ("2 פיתות") belongs to it, as long
            // as it hasn't already been claimed by an earlier match. The item's
            // own unit may sit in between — "200 גרם אורז" — so step over that
            // one word, and only that one.
            var amount: Double? = null
            var numberAt = i - 1
            val unit = item.defaultUnit?.let { HebrewFoodText.normalize(it) }
            if (numberAt >= 0 && !unit.isNullOrBlank() &&
                normalizedTokens[numberAt] == unit && !consumed[numberAt]
            ) {
                numberAt -= 1
            }
            if (numberAt >= 0 && !consumed[numberAt]) {
                HebrewFoodText.quantityFor(normalizedTokens[numberAt])?.let {
                    amount = it
                    // Consume the number and anything skipped over to reach it.
                    for (k in numberAt until i) consumed[k] = true
                }
            }

            var end = i + length

            // Hebrew puts the amount after the food at least as often as before
            // it — "אבטיח 60 גרם" is the ordinary way to say it, and reading
            // only backwards left the 60 as leftover text that went to the AI
            // as a separate question.
            //
            // Guarded, because a forward number can belong to the NEXT food:
            // in "פיתה 2 ביצים" the 2 is the eggs'. So it is only taken when
            // the item's own unit follows it, or when nothing does.
            if (amount == null && end < normalizedTokens.size && !consumed[end]) {
                val forward = HebrewFoodText.quantityFor(normalizedTokens[end])
                if (forward != null) {
                    val after = end + 1
                    val unitFollows = after < normalizedTokens.size &&
                        !unit.isNullOrBlank() && normalizedTokens[after] == unit
                    val nothingFollows = after >= normalizedTokens.size
                    if (unitFollows || nothingFollows) {
                        amount = forward
                        end = if (unitFollows) after + 1 else after
                    }
                }
            }

            for (k in i until end) consumed[k] = true
            matches += SavedItemMatch(item, amount)
            i = end
        }

        val remainder = originalTokens.indices
            .filterNot { consumed[it] }
            .joinToString(" ") { originalTokens[it] }

        return SavedItemExtraction(matches, remainder)
    }

    /**
     * The longest saved-item name that matches starting at [index], or null if
     * nothing matches or the longest match is a tie between two different items.
     */
    private fun matchAt(
        index: Int,
        normalizedTokens: List<String>,
        candidates: List<Pair<SavedItem, List<String>>>,
    ): Pair<SavedItem, Int>? {
        val byLength = candidates.groupBy { it.second.size }.toSortedMap(compareByDescending { it })

        for ((length, group) in byLength) {
            if (index + length > normalizedTokens.size) continue
            val slice = normalizedTokens.subList(index, index + length)
            val matching = group.filter { sliceMatches(slice, it.second) }
            when (matching.size) {
                0 -> continue
                1 -> return matching.first().first to length
                else -> return null // two saved items share this name — ambiguous, don't guess
            }
        }
        return null
    }

    /**
     * Same as `slice == candidate`, but tolerating a plural ("ביצים" for a
     * saved "ביצה") and, on the first word only, a fused "and" — Hebrew writes
     * "pita and egg" as "פיתה וביצה", not "פיתה ו ביצה". The ו only ever lands
     * on the word right after it, never buried inside a multi-word name.
     */
    private fun sliceMatches(slice: List<String>, candidate: List<String>): Boolean {
        if (slice.size != candidate.size) return false
        return slice.indices.all { idx ->
            HebrewFoodText.tokenMatches(slice[idx], candidate[idx], allowVav = idx == 0)
        }
    }
}

/**
 * The matched item as a diary line.
 *
 * The saved values describe one base portion, so the scale is the ratio of the
 * written amount to that base — not the written amount itself. For an item
 * based on 100 grams, "200" means twice the numbers, not two hundred times
 * them.
 */
fun SavedItemMatch.toMealItem(): MealItem {
    val base = (item.defaultQuantity ?: 1.0).takeIf { it > 0.0 } ?: 1.0
    val quantity = amount ?: base
    val ratio = quantity / base

    return MealItem(
        name = item.name,
        quantity = quantity,
        unit = item.defaultUnit ?: "יחידה",
        calories = Math.round(item.calories * ratio).toInt(),
        proteinG = Math.round(item.proteinG * ratio * 10) / 10.0,
        carbsG = item.carbsG?.let { Math.round(it * ratio * 10) / 10.0 },
        fatG = item.fatG?.let { Math.round(it * ratio * 10) / 10.0 },
        fiberG = item.fiberG?.let { Math.round(it * ratio * 10) / 10.0 },
        confidence = 1.0,
    )
}
